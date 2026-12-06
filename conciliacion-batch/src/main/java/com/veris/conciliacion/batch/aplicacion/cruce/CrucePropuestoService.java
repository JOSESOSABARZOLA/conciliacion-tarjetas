package com.veris.conciliacion.batch.aplicacion.cruce;

import com.veris.conciliacion.batch.aplicacion.auditoria.AuditoriaService;
import com.veris.conciliacion.batch.aplicacion.corte.CorteQueryService;
import com.veris.conciliacion.batch.aplicacion.cruce.CruceNoValido.Motivo;
import com.veris.conciliacion.batch.aplicacion.cruce.CrucePropuestoQueryService.CrucePropuesto;
import com.veris.conciliacion.batch.aplicacion.cruce.CrucePropuestoQueryService.CuentaPorCobrarDelCruce;
import com.veris.conciliacion.batch.aplicacion.errores.ErrorConciliacionService;
import com.veris.conciliacion.batch.aplicacion.voucher.EstadoVoucherService;
import com.veris.conciliacion.batch.persistencia.cruce.MatchRepository;
import com.veris.conciliacion.batch.persistencia.cruce.MatchRepository.MatchFila;
import com.veris.conciliacion.core.puertos.Reloj;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Lo que una persona decide sobre un cruce propuesto (SCR-009; HU-020; AP-264): confirmarlo, rechazarlo o cruzar el vale
 * con otra de sus candidatas. Ninguna de las tres cambia los datos del vale ni los de la cuenta por cobrar (AP-262): solo
 * queda la decisión, con quién, cuándo y por qué.
 */
@Service
public class CrucePropuestoService {

    /** La regla con que se guarda el cruce de quien elige otra candidata. */
    public static final String REGLA_DE_LA_ELECCION = "eleccion-de-candidata";

    private static final String TABLA = "matches";
    private static final String CONFIRMADO = "CONFIRMADO";
    private static final String RECHAZADO = "RECHAZADO";

    private final MatchRepository matches;
    private final CrucePropuestoQueryService consultas;
    private final CorteQueryService cortes;
    private final EstadoVoucherService estados;
    private final ErrorConciliacionService errores;
    private final AuditoriaService auditoria;
    private final Reloj reloj;
    private final TransactionTemplate transaccion;

    public CrucePropuestoService(
            MatchRepository matches,
            CrucePropuestoQueryService consultas,
            CorteQueryService cortes,
            EstadoVoucherService estados,
            ErrorConciliacionService errores,
            AuditoriaService auditoria,
            Reloj reloj,
            PlatformTransactionManager transacciones) {
        this.matches = matches;
        this.consultas = consultas;
        this.cortes = cortes;
        this.estados = estados;
        this.errores = errores;
        this.auditoria = auditoria;
        this.reloj = reloj;
        this.transaccion = new TransactionTemplate(transacciones);
    }

    /**
     * Un cruce confirmado por una persona.
     *
     * @param matchId el cruce que queda vivo: el propuesto o, si se eligió otra candidata, el nuevo
     */
    public record Confirmado(long matchId, String estado, long confirmadoPor, OffsetDateTime confirmadoAt) {}

    /** Un cruce del lote que no se pudo confirmar, con su motivo. */
    public record NoConfirmado(long matchId, String quePaso, String porQue) {}

    /** Lo que pasó con cada cruce de un lote. */
    public record ResultadoDelLote(List<Confirmado> confirmados, List<NoConfirmado> noConfirmados) {}

    /**
     * Confirma un cruce propuesto: queda quién y cuándo, y su vale conciliado (CA-020-02). Con otra candidata, la
     * propuesta queda rechazada y el vale cruzado a mano con la elegida (CA-020-03).
     *
     * @param partidaElegidaId la cuenta por cobrar elegida; vacía, o la del propio cruce, lo confirma tal cual
     * @throws CruceNoValido si el cruce ya no está propuesto (CA-020-04), su corte está cerrado o la elegida no es una de
     *     sus candidatas
     */
    @Transactional
    public Confirmado confirmar(long matchId, Optional<Long> partidaElegidaId, long usuarioId) {
        return confirmarUno(matchId, partidaElegidaId, usuarioId);
    }

    /**
     * Rechaza un cruce propuesto: queda quién, cuándo y por qué; el vale vuelve a la bandeja de errores y ese par no se
     * vuelve a proponer (OPA-033).
     *
     * @return el estado en que queda el cruce
     * @throws CruceNoValido si el cruce ya no está propuesto o su corte está cerrado
     */
    @Transactional
    public String rechazar(long matchId, String motivo, long usuarioId) {
        CrucePropuesto cruce = propuestoDeCorteAbierto(matchId);
        OffsetDateTime ahora = reloj.ahora().atOffset(ZoneOffset.UTC);
        if (!matches.rechazar(matchId, usuarioId, ahora)) {
            throw noPropuesto(matchId);
        }
        soloUno(estados.rechazarPropuesta(List.of(cruce.vale().id())), cruce);
        long error = errores.abrirPorPropuestaRechazada(
                cruce.vale().id(),
                cruce.vale().liquidacionId().orElse(null),
                cruce.vale().corteId(),
                motivo,
                cruce.cuentaPorCobrar().id(),
                cruce.cuentaPorCobrar().identidadHash());
        auditoria.registrar(
                usuarioId,
                "MATCH_RECHAZADO",
                TABLA,
                matchId,
                Map.of(
                        "transaccion_id", Long.toString(cruce.vale().id()),
                        "partida_erp_id", Long.toString(cruce.cuentaPorCobrar().id()),
                        "error_id", Long.toString(error),
                        "motivo", motivo));
        return RECHAZADO;
    }

    /**
     * Confirma varias propuestas, cada una en su transacción: la que ya no está propuesta, o es de un corte cerrado, no
     * deshace las demás. Si alguna tiene candidatas alternas, no se confirma ninguna: esas se revisan una a una (OPA-034).
     *
     * @throws CruceNoValido si alguna propuesta tiene candidatas alternas
     */
    public ResultadoDelLote confirmarLote(List<Long> matchIds, long usuarioId) {
        List<Long> pedidos = matchIds.stream().distinct().toList();
        List<Long> conAlternas = pedidos.stream()
                .filter(matchId -> consultas
                        .porId(matchId)
                        .filter(cruce -> cruce.candidatasAlternas() > 0)
                        .isPresent())
                .toList();
        if (!conAlternas.isEmpty()) {
            throw new CruceNoValido(
                    Motivo.LOTE_CON_CANDIDATOS_ALTERNOS,
                    "Los cruces " + conAlternas + " tienen candidatas alternas: se confirman uno a uno");
        }
        List<Confirmado> confirmados = new ArrayList<>();
        List<NoConfirmado> noConfirmados = new ArrayList<>();
        for (long matchId : pedidos) {
            if (consultas.porId(matchId).isEmpty()) {
                noConfirmados.add(new NoConfirmado(matchId, "No se confirmó", "No existe el cruce " + matchId));
                continue;
            }
            try {
                confirmados.add(transaccion.execute(estado -> confirmarUno(matchId, Optional.empty(), usuarioId)));
            } catch (CruceNoValido e) {
                noConfirmados.add(new NoConfirmado(matchId, "No se confirmó", e.getMessage()));
            }
        }
        return new ResultadoDelLote(confirmados, noConfirmados);
    }

    private Confirmado confirmarUno(long matchId, Optional<Long> partidaElegidaId, long usuarioId) {
        CrucePropuesto cruce = propuestoDeCorteAbierto(matchId);
        OffsetDateTime ahora = reloj.ahora().atOffset(ZoneOffset.UTC);
        Optional<Long> otra = partidaElegidaId.filter(
                elegida -> elegida != cruce.cuentaPorCobrar().id());
        if (otra.isPresent()) {
            return cruzarConOtra(cruce, otra.get(), usuarioId, ahora);
        }
        if (!matches.confirmar(matchId, usuarioId, ahora)) {
            throw noPropuesto(matchId);
        }
        soloUno(estados.conciliarPropuesta(List.of(cruce.vale().id())), cruce);
        auditoria.registrar(
                usuarioId,
                "MATCH_CONFIRMADO",
                TABLA,
                matchId,
                Map.of(
                        "transaccion_id", Long.toString(cruce.vale().id()),
                        "partida_erp_id", Long.toString(cruce.cuentaPorCobrar().id()),
                        "regla", cruce.regla()));
        return new Confirmado(matchId, CONFIRMADO, usuarioId, ahora);
    }

    /** La propuesta queda rechazada y el vale cruzado a mano con la candidata elegida; el vale queda conciliado. */
    private Confirmado cruzarConOtra(CrucePropuesto cruce, long elegidaId, long usuarioId, OffsetDateTime ahora) {
        CuentaPorCobrarDelCruce elegida = consultas.candidatas(cruce.matchId()).orElseThrow().stream()
                .map(CrucePropuestoQueryService.Candidata::cuentaPorCobrar)
                .filter(candidata -> candidata.id() == elegidaId)
                .findFirst()
                .orElseThrow(() -> new CruceNoValido(
                        Motivo.CANDIDATA_NO_VALIDA,
                        "La cuenta por cobrar " + elegidaId + " no es una candidata del cruce " + cruce.matchId()));
        MatchFila propuesto = matches.porId(cruce.matchId()).orElseThrow();
        if (!matches.rechazar(cruce.matchId(), usuarioId, ahora)) {
            throw noPropuesto(cruce.matchId());
        }
        long manual;
        try {
            manual = matches.insertarManual(
                    cruce.vale().id(),
                    elegida.id(),
                    elegida.identidadHash(),
                    REGLA_DE_LA_ELECCION,
                    propuesto.bankPackId(),
                    usuarioId,
                    ahora);
        } catch (DuplicateKeyException e) {
            throw new CruceNoValido(
                    Motivo.CANDIDATA_OCUPADA,
                    "La cuenta por cobrar " + elegidaId + " ya está cruzada con otro vale: vuelva a cargar la lista");
        }
        soloUno(estados.conciliarPropuesta(List.of(cruce.vale().id())), cruce);
        auditoria.registrar(
                usuarioId,
                "MATCH_RECHAZADO",
                TABLA,
                cruce.matchId(),
                Map.of(
                        "transaccion_id", Long.toString(cruce.vale().id()),
                        "partida_erp_id", Long.toString(cruce.cuentaPorCobrar().id()),
                        "motivo", "Se eligió otra cuenta por cobrar",
                        "match_elegido_id", Long.toString(manual)));
        auditoria.registrar(
                usuarioId,
                "MATCH_CONFIRMADO",
                TABLA,
                manual,
                Map.of(
                        "transaccion_id", Long.toString(cruce.vale().id()),
                        "partida_erp_id", Long.toString(elegida.id()),
                        "regla", REGLA_DE_LA_ELECCION,
                        "match_propuesto_id", Long.toString(cruce.matchId())));
        return new Confirmado(manual, CONFIRMADO, usuarioId, ahora);
    }

    private CrucePropuesto propuestoDeCorteAbierto(long matchId) {
        CrucePropuesto cruce = consultas
                .porId(matchId)
                .orElseThrow(() -> new IllegalArgumentException("No existe el cruce " + matchId));
        boolean cerrado = cortes.porId(cruce.vale().corteId())
                .filter(corte -> "CERRADO".equals(corte.estado()))
                .isPresent();
        if (cerrado) {
            throw new CruceNoValido(
                    Motivo.CORTE_CERRADO, "El corte " + cruce.vale().corteId() + " está cerrado: solo se consulta");
        }
        if (!"PROPUESTO".equals(cruce.estado())) {
            throw noPropuesto(matchId);
        }
        return cruce;
    }

    /** El vale de una propuesta tiene que estar esperando esa decisión: si no, los datos no son coherentes. */
    private static void soloUno(int cambiados, CrucePropuesto cruce) {
        if (cambiados != 1) {
            throw new IllegalStateException(
                    "El vale " + cruce.vale().id() + " del cruce " + cruce.matchId() + " no estaba por confirmar");
        }
    }

    private static CruceNoValido noPropuesto(long matchId) {
        return new CruceNoValido(
                Motivo.CRUCE_NO_PROPUESTO,
                "El cruce " + matchId + " ya no está propuesto: otra persona lo resolvió antes");
    }
}
