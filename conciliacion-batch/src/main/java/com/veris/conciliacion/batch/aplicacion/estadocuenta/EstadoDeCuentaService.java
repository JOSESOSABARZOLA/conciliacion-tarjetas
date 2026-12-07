package com.veris.conciliacion.batch.aplicacion.estadocuenta;

import com.veris.conciliacion.batch.aplicacion.auditoria.AuditoriaService;
import com.veris.conciliacion.batch.aplicacion.catalogos.CatalogoQueryService;
import com.veris.conciliacion.batch.aplicacion.corte.CorteQueryService;
import com.veris.conciliacion.batch.aplicacion.corte.CorteQueryService.CorteDeBanco;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaNoValido.Motivo;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.LineaDeLiquidacion;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.Resultado;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.Resumen;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService.MovimientoBancario;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaService;
import com.veris.conciliacion.batch.aplicacion.parametros.BankPackQueryService;
import com.veris.conciliacion.batch.aplicacion.voucher.LiquidacionQueryService;
import com.veris.conciliacion.batch.aplicacion.voucher.LiquidacionService;
import com.veris.conciliacion.batch.persistencia.estadocuenta.CruceBancarioRepository;
import com.veris.conciliacion.batch.persistencia.estadocuenta.CruceBancarioRepository.CruceFila;
import com.veris.conciliacion.batch.persistencia.estadocuenta.CruceBancarioRepository.PropuestaNueva;
import com.veris.conciliacion.core.canonical.Money;
import com.veris.conciliacion.core.puertos.Reloj;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * El dueño de {@code cruces_bancarios} (CMP-EST): propone el cruce de cada liquidación con su acreditación, que una
 * persona confirma o rechaza (D-3; HU-041; AP-226). Al confirmar, la liquidación queda conciliada con el banco con la
 * fecha de pago real de la acreditación (DIN-13) y el movimiento, conciliado. Tolerancia cero (AP-277): el crédito con
 * otro monto también se propone, y quien lo acepta deja su justificación; no genera ningún asiento contable.
 */
@Service
public class EstadoDeCuentaService {

    /** La regla con que se propone el crédito del mismo monto, provisional hasta Q-98 (AP-226). */
    static final String REGLA = "liquidacion-5-digitos-y-monto (DIN-11, DIN-14; provisional AP-226)";

    /** La regla con que se propone el crédito con otro monto, para que una persona decida (AP-277). */
    static final String REGLA_CON_OTRO_MONTO = "liquidacion-5-digitos-con-otro-monto (DIN-11; tolerancia cero AP-277)";

    private static final String TABLA = "cruces_bancarios";
    private static final String PROPUESTO = "PROPUESTO";

    /** Lo que queda tras confirmar o rechazar: la liquidación y su corte, para volver a mostrarla. */
    public record Tratado(long liquidacionId, long corteId) {}

    private final CruceBancarioRepository cruces;
    private final EstadoDeCuentaQueryService consultas;
    private final CorteQueryService cortes;
    private final CatalogoQueryService catalogos;
    private final BankPackQueryService packs;
    private final IngestaQueryService ingestaConsultas;
    private final IngestaService ingesta;
    private final LiquidacionQueryService liquidacionesConsulta;
    private final LiquidacionService liquidaciones;
    private final AuditoriaService auditoria;
    private final Reloj reloj;

    public EstadoDeCuentaService(
            CruceBancarioRepository cruces,
            EstadoDeCuentaQueryService consultas,
            CorteQueryService cortes,
            CatalogoQueryService catalogos,
            BankPackQueryService packs,
            IngestaQueryService ingestaConsultas,
            IngestaService ingesta,
            LiquidacionQueryService liquidacionesConsulta,
            LiquidacionService liquidaciones,
            AuditoriaService auditoria,
            Reloj reloj) {
        this.cruces = cruces;
        this.consultas = consultas;
        this.cortes = cortes;
        this.catalogos = catalogos;
        this.packs = packs;
        this.ingestaConsultas = ingestaConsultas;
        this.ingesta = ingesta;
        this.liquidacionesConsulta = liquidacionesConsulta;
        this.liquidaciones = liquidaciones;
        this.auditoria = auditoria;
        this.reloj = reloj;
    }

    /**
     * Propone el cruce de cada liquidación que tiene un único crédito con sus 5 dígitos, con el mismo monto o con otro
     * (OPA-075; AP-277). No propone el de una liquidación que no debía recibir nada: el cruce pide importes mayores que
     * cero. Lo ya propuesto, confirmado o rechazado no cambia.
     *
     * @return cuántas liquidaciones quedan en cada resultado
     * @throws EstadoDeCuentaNoValido si el corte está cerrado o no hay ningún estado de cuenta cargado
     */
    @Transactional
    public Resumen cruzar(long corteId) {
        CorteDeBanco corte = abierto(corteId);
        if (!ingestaConsultas.hayEstadoDeCuenta()) {
            throw new EstadoDeCuentaNoValido(
                    Motivo.SIN_ESTADO_DE_CUENTA, "No hay ningún estado de cuenta cargado: cárguelo en la ingesta");
        }
        long bankPackId = catalogos
                .codigoDeBanco(corte.bancoId())
                .flatMap(packs::packDe)
                .orElseThrow(() -> new IllegalStateException("El banco del corte no tiene un pack habilitado"))
                .bankPackId();
        List<LineaDeLiquidacion> porCruzar = consultas.vista(corteId).orElseThrow().liquidaciones().stream()
                .filter(EstadoDeCuentaQueryService::porProponer)
                .filter(EstadoDeCuentaService::importesPositivos)
                .toList();
        for (LineaDeLiquidacion linea : porCruzar) {
            MovimientoBancario credito = linea.acreditacion().orElseThrow();
            cruces.proponer(new PropuestaNueva(
                    linea.bancoId(),
                    bankPackId,
                    linea.resultado() == Resultado.POR_CRUZAR ? REGLA : REGLA_CON_OTRO_MONTO,
                    linea.liquidacionId(),
                    credito.id(),
                    linea.valorEsperado().valor(),
                    credito.valor().valor()));
        }
        return consultas.vista(corteId).orElseThrow().resumen();
    }

    private static boolean importesPositivos(LineaDeLiquidacion linea) {
        return linea.valorEsperado().compareTo(Money.CERO) > 0
                && linea.acreditacion().orElseThrow().valor().compareTo(Money.CERO) > 0;
    }

    /**
     * Confirma un cruce propuesto (OPA-077): la liquidación queda conciliada con el banco, con la fecha de su
     * acreditación como fecha de pago real (DIN-13), y el movimiento, conciliado. Si el crédito tiene otro monto, quien
     * confirma acepta la diferencia con su justificación, que queda en la auditoría con la diferencia (AP-277).
     *
     * @param justificacion por qué se acepta la diferencia; obligatoria si la hay
     * @throws EstadoDeCuentaNoValido si el corte está cerrado, el cruce ya no está propuesto o falta la justificación
     */
    @Transactional
    public Tratado confirmar(long cruceId, Optional<String> justificacion, long usuarioId) {
        CruceFila cruce = cruces.porId(cruceId).orElseThrow();
        long corteId = liquidacionesConsulta.corteDe(cruce.liquidacionId()).orElseThrow();
        abierto(corteId);
        Optional<String> porQue = justificacion.map(String::strip).filter(texto -> !texto.isEmpty());
        boolean conDiferencia = cruce.diferencia() != null && cruce.diferencia().signum() != 0;
        if (conDiferencia && porQue.isEmpty() && PROPUESTO.equals(cruce.estado())) {
            throw new EstadoDeCuentaNoValido(
                    Motivo.JUSTIFICACION_OBLIGATORIA,
                    "El monto acreditado difiere en " + Money.exacto(cruce.diferencia())
                            + " de lo que se debía pagar: escriba por qué acepta la diferencia");
        }
        if (!cruces.confirmar(cruceId, usuarioId, reloj.ahora().atOffset(ZoneOffset.UTC))) {
            throw noPropuesto(cruceId, cruce.estado());
        }
        MovimientoBancario credito = ingestaConsultas
                .movimientosBancarios(List.of(cruce.partidaId()))
                .getFirst();
        liquidaciones.conciliarConBanco(cruce.liquidacionId(), credito.fecha());
        ingesta.conciliarMovimiento(cruce.partidaId());
        Map<String, String> detalle = new LinkedHashMap<>();
        detalle.put("liquidacion_id", Long.toString(cruce.liquidacionId()));
        detalle.put("partida_estado_cuenta_id", Long.toString(cruce.partidaId()));
        detalle.put("fecha_pago_real", credito.fecha().toString());
        if (conDiferencia) {
            detalle.put("diferencia", Money.exacto(cruce.diferencia()).toString());
        }
        porQue.ifPresent(texto -> detalle.put("justificacion", texto));
        auditoria.registrar(usuarioId, "CRUCE_BANCARIO_CONFIRMADO", TABLA, cruceId, detalle);
        return new Tratado(cruce.liquidacionId(), corteId);
    }

    /**
     * Rechaza un cruce propuesto (OPA-078): el movimiento sigue pendiente y ese par no se vuelve a proponer.
     *
     * @throws EstadoDeCuentaNoValido si el corte está cerrado o el cruce ya no está propuesto
     */
    @Transactional
    public Tratado rechazar(long cruceId, String motivo, long usuarioId) {
        CruceFila cruce = cruces.porId(cruceId).orElseThrow();
        long corteId = liquidacionesConsulta.corteDe(cruce.liquidacionId()).orElseThrow();
        abierto(corteId);
        if (!cruces.rechazar(cruceId, usuarioId, reloj.ahora().atOffset(ZoneOffset.UTC))) {
            throw noPropuesto(cruceId, cruce.estado());
        }
        auditoria.registrar(
                usuarioId,
                "CRUCE_BANCARIO_RECHAZADO",
                TABLA,
                cruceId,
                Map.of("liquidacion_id", Long.toString(cruce.liquidacionId()), "motivo", motivo));
        return new Tratado(cruce.liquidacionId(), corteId);
    }

    /** Si existe el cruce: el controlador responde 404 si no. */
    @Transactional(readOnly = true)
    public boolean existe(long cruceId) {
        return cruces.porId(cruceId).isPresent();
    }

    private CorteDeBanco abierto(long corteId) {
        CorteDeBanco corte = cortes.porId(corteId).orElseThrow();
        if ("CERRADO".equals(corte.estado())) {
            throw new EstadoDeCuentaNoValido(
                    Motivo.CORTE_CERRADO, "El corte " + corteId + " está cerrado: solo se consulta");
        }
        return corte;
    }

    private static EstadoDeCuentaNoValido noPropuesto(long cruceId, String estado) {
        return new EstadoDeCuentaNoValido(
                Motivo.CRUCE_NO_PROPUESTO, "El cruce " + cruceId + " está " + estado + ": ya no se puede tratar");
    }
}
