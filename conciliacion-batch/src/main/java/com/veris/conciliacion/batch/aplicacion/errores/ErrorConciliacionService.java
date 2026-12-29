package com.veris.conciliacion.batch.aplicacion.errores;

import com.veris.conciliacion.batch.aplicacion.auditoria.AuditoriaService;
import com.veris.conciliacion.batch.aplicacion.catalogos.CatalogoQueryService;
import com.veris.conciliacion.batch.aplicacion.corte.CorteQueryService;
import com.veris.conciliacion.batch.aplicacion.cruce.CruceService;
import com.veris.conciliacion.batch.aplicacion.cruce.CruceService.LineaACruzar;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService.LineaDeCobro;
import com.veris.conciliacion.batch.aplicacion.parametros.BankPackQueryService;
import com.veris.conciliacion.batch.aplicacion.parametros.PackDesplegado;
import com.veris.conciliacion.batch.aplicacion.voucher.EstadoVoucherService;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService.ValeDelSobrante;
import com.veris.conciliacion.batch.persistencia.errores.ErrorConciliacionRepository;
import com.veris.conciliacion.batch.persistencia.errores.ErrorConciliacionRepository.ErrorNuevo;
import com.veris.conciliacion.batch.persistencia.errores.ErrorConciliacionRepository.Reclasificacion;
import com.veris.conciliacion.batch.persistencia.errores.ErrorConciliacionRepository.ResolucionPorCruce;
import com.veris.conciliacion.batch.persistencia.errores.SobranteRepository;
import com.veris.conciliacion.batch.persistencia.errores.SobranteRepository.SobranteNuevo;
import com.veris.conciliacion.core.canonical.Money;
import com.veris.conciliacion.core.exporterp.TextoDeSobrante;
import com.veris.conciliacion.core.matching.ErrorDelVoucher;
import com.veris.conciliacion.core.puertos.Reloj;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;

/** El dueño de {@code errores_conciliacion} (CMP-EXC). */
@Service
public class ErrorConciliacionService {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String TABLA = "errores_conciliacion";
    private static final String CORTE_CERRADO = "CERRADO";

    /** Las acciones de la bandeja (OPA-027). */
    public enum Accion {
        RECLASIFICAR,
        ACEPTAR_AJUSTE,
        MARCAR_INVESTIGACION,
        CORREGIR_VOUCHER,
        DERIVAR_SOBRANTE,
        DESCARTAR,
        /** Conciliar el vale con las varias líneas en que AX registró su cobro (AP-364; EXC-03). */
        CONCILIAR_VARIAS_LINEAS
    }

    /** El motivo del error cuya diferencia de valor se acepta (AP-367). */
    public static final String MOTIVO_DIFERENCIA = "DIF_VALOR_CENTAVOS";

    /** Qué importe lleva al ERP el vale de una diferencia aceptada: el suyo o el de la cuenta por cobrar (AP-367; D1). */
    public enum ImporteAlErp {
        VALE,
        CXC
    }

    /** El motivo del error que se concilia con sus varias líneas. */
    public static final String MOTIVO_VARIAS_LINEAS = "PARTIDA_EN_VARIAS_LINEAS";

    /** Por qué cada acción que aún no se hace no está disponible (AP-223). */
    public static final Map<Accion, String> NO_DISPONIBLES = noDisponibles();

    /** El motivo del catálogo para lo que no decide el cruce, como una propuesta rechazada por una persona. */
    private static final String MOTIVO_OTRO = "OTRO";

    /**
     * Lo que se puede hacer con un error que una persona puede tratar (AP-223); derivar a sobrante, solo si su vale pasa
     * VF-28 (AP-225).
     */
    public static List<Accion> disponibles(boolean derivable) {
        return derivable
                ? List.of(Accion.DESCARTAR, Accion.MARCAR_INVESTIGACION, Accion.DERIVAR_SOBRANTE)
                : List.of(Accion.DESCARTAR, Accion.MARCAR_INVESTIGACION);
    }

    /**
     * Lo mismo, y conciliar con sus varias líneas si el error es de una partida en varias líneas (AP-364), o aceptar la
     * diferencia si es una diferencia de valor (AP-367).
     */
    public static List<Accion> disponibles(boolean derivable, String motivo) {
        List<Accion> acciones = new ArrayList<>(disponibles(derivable));
        if (MOTIVO_VARIAS_LINEAS.equals(motivo)) {
            acciones.add(Accion.CONCILIAR_VARIAS_LINEAS);
        }
        if (MOTIVO_DIFERENCIA.equals(motivo)) {
            acciones.add(Accion.ACEPTAR_AJUSTE);
        }
        return List.copyOf(acciones);
    }

    /** Un error que entra en un reproceso, con su vale. */
    public record ErrorDeReproceso(long id, long voucherId) {}

    /** El cruce con que se resolvió el vale de un error en reproceso. */
    public record CruceDelVale(long voucherId, long cruceId) {}

    /** Un error tratado y el estado en que queda. */
    public record Aplicado(long errorId, String estado) {}

    /** Un error que no se pudo tratar, con lo que pasó y por qué. */
    public record Rechazado(long errorId, String quePaso, String porQue) {}

    /** El resultado de una acción en lote, fila por fila (TRX-09). */
    public record ResultadoDeAccion(List<Aplicado> aplicados, List<Rechazado> rechazados) {}

    private final ErrorConciliacionRepository errores;
    private final SobranteRepository sobrantes;
    private final CorteQueryService cortes;
    private final VoucherQueryService vouchers;
    private final EstadoVoucherService estados;
    private final VerificacionDeSobrante verificacion;
    private final CatalogoQueryService catalogos;
    private final BankPackQueryService packs;
    private final IngestaQueryService ingesta;
    private final CruceService cruces;
    private final AuditoriaService auditoria;
    private final Reloj reloj;
    private final TransactionTemplate transaccion;

    public ErrorConciliacionService(
            ErrorConciliacionRepository errores,
            SobranteRepository sobrantes,
            CorteQueryService cortes,
            VoucherQueryService vouchers,
            EstadoVoucherService estados,
            VerificacionDeSobrante verificacion,
            CatalogoQueryService catalogos,
            BankPackQueryService packs,
            IngestaQueryService ingesta,
            CruceService cruces,
            AuditoriaService auditoria,
            Reloj reloj,
            PlatformTransactionManager transacciones) {
        this.errores = errores;
        this.sobrantes = sobrantes;
        this.cortes = cortes;
        this.vouchers = vouchers;
        this.estados = estados;
        this.verificacion = verificacion;
        this.catalogos = catalogos;
        this.packs = packs;
        this.ingesta = ingesta;
        this.cruces = cruces;
        this.auditoria = auditoria;
        this.reloj = reloj;
        this.transaccion = new TransactionTemplate(transacciones);
    }

    /**
     * Un error de la corrida, con dónde está su vale.
     *
     * @param liquidacionId la liquidación del vale
     * @param corteId el corte del vale
     */
    public record ErrorDeCorrida(ErrorDelVoucher error, Long liquidacionId, long corteId) {}

    /**
     * Lo no cruzado de un bloque de la corrida, abierto y con su motivo (HU-036), en su transacción (TRX-04). Las
     * candidatas se guardan por su fila y su identidad, sin sus datos. Un vale cuyo error se descartó no vuelve a la
     * bandeja (AP-223).
     */
    @Transactional
    public void registrar(long corridaId, List<ErrorDeCorrida> bloque) {
        errores.insertar(bloque.stream()
                .map(deCorrida -> new ErrorNuevo(
                        deCorrida.error().voucherId(),
                        corridaId,
                        deCorrida.liquidacionId(),
                        deCorrida.corteId(),
                        deCorrida.error().motivo().name(),
                        deCorrida.error().detalle(),
                        candidatos(deCorrida.error())))
                .toList());
    }

    /**
     * El vale de un cruce propuesto que una persona rechazó vuelve a la bandeja: abierto, con el motivo {@code OTRO},
     * lo que dijo quien lo rechazó y la cuenta por cobrar rechazada como candidata (AP-264).
     *
     * @return el id del error
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public long abrirPorPropuestaRechazada(
            long voucherId, Long liquidacionId, long corteId, String porQue, long partidaId, String identidadHash) {
        ArrayNode candidatos = JSON.createArrayNode();
        candidatos.addObject().put("partida_erp_id", partidaId).put("identidad_hash", identidadHash);
        return errores.abrirPorRechazo(
                voucherId,
                liquidacionId,
                corteId,
                MOTIVO_OTRO,
                "Una persona rechazó el cruce propuesto: " + porQue,
                candidatos.toString());
    }

    /**
     * Aplica una acción a cada error, cada uno en su transacción (TRX-09): lo que falla en uno no deshace los demás.
     * Están disponibles descartar, marcar para investigación, derivar a sobrante, conciliar con varias líneas (AP-364) y
     * aceptar una diferencia de valor (AP-367); las demás se rechazan fila a fila con su motivo.
     *
     * @param justificacion obligatoria al descartar (VF-27), al conciliar con varias líneas y al aceptar una diferencia
     * @param usuarioId quien actúa; al marcar en lote, también a quien se asigna
     */
    public ResultadoDeAccion aplicar(
            Accion accion, List<Long> errorIds, Optional<String> justificacion, long usuarioId) {
        return aplicar(accion, errorIds, justificacion, Optional.empty(), usuarioId);
    }

    /**
     * Lo mismo, con el importe que lleva al ERP el vale de una diferencia aceptada (AP-367), obligatorio para
     * {@link Accion#ACEPTAR_AJUSTE}.
     */
    public ResultadoDeAccion aplicar(
            Accion accion,
            List<Long> errorIds,
            Optional<String> justificacion,
            Optional<ImporteAlErp> importe,
            long usuarioId) {
        List<Aplicado> aplicados = new ArrayList<>();
        List<Rechazado> rechazados = new ArrayList<>();
        for (long errorId : errorIds) {
            if (NO_DISPONIBLES.containsKey(accion)) {
                rechazados.add(new Rechazado(
                        errorId, "La acción " + accion + " aún no está disponible", NO_DISPONIBLES.get(accion)));
                continue;
            }
            Optional<String> noTratable = noTratable(errorId)
                    .or(() -> accion == Accion.DERIVAR_SOBRANTE ? noDerivable(errorId) : Optional.empty())
                    .or(() -> accion == Accion.CONCILIAR_VARIAS_LINEAS
                            ? comprobarVariasLineas(errorId).problema()
                            : Optional.empty())
                    .or(() -> accion == Accion.ACEPTAR_AJUSTE
                            ? comprobarDiferencia(errorId).problema()
                            : Optional.empty());
            if (noTratable.isPresent()) {
                rechazados.add(new Rechazado(errorId, "No se aplicó " + accion, noTratable.get()));
                continue;
            }
            Optional<String> estado;
            try {
                estado = transaccion.execute(estadoDeLaTransaccion -> {
                    Optional<String> nuevo = switch (accion) {
                        case DESCARTAR -> descartarUno(errorId, justificacion.orElseThrow(), usuarioId);
                        case MARCAR_INVESTIGACION -> investigarUno(errorId, usuarioId, usuarioId);
                        case DERIVAR_SOBRANTE -> derivarUno(errorId, usuarioId);
                        case CONCILIAR_VARIAS_LINEAS ->
                            conciliarVariasLineasUno(errorId, justificacion.orElseThrow(), usuarioId);
                        case ACEPTAR_AJUSTE ->
                            aceptarDiferenciaUno(
                                    errorId, justificacion.orElseThrow(), importe.orElseThrow(), usuarioId);
                        default -> Optional.empty();
                    };
                    if (nuevo.isEmpty()) {
                        estadoDeLaTransaccion.setRollbackOnly();
                    }
                    return nuevo;
                });
            } catch (DuplicateKeyException e) {
                rechazados.add(new Rechazado(
                        errorId,
                        "No se aplicó " + accion,
                        "Una cuenta por cobrar del error ya está cruzada con otro vale: vuelva a cargar la bandeja"));
                continue;
            }
            estado.ifPresentOrElse(
                    nuevo -> aplicados.add(new Aplicado(errorId, nuevo)),
                    () -> rechazados.add(new Rechazado(
                            errorId,
                            "No se aplicó " + accion,
                            "El error cambió de estado mientras tanto: vuelva a cargar la bandeja")));
        }
        return new ResultadoDeAccion(aplicados, rechazados);
    }

    /**
     * Marca un error para investigación y lo asigna (OPA-028).
     *
     * @return el estado en que queda
     * @throws ErrorNoTratable si no existe, su corte está cerrado o ya no se puede tratar
     */
    @Transactional
    public String investigar(long errorId, long asignadoA, long usuarioId) {
        noTratable(errorId).ifPresent(motivo -> {
            throw new ErrorNoTratable(motivo);
        });
        return investigarUno(errorId, asignadoA, usuarioId)
                .orElseThrow(() -> new ErrorNoTratable("El error " + errorId + " ya no se puede investigar"));
    }

    /** Los errores que un reproceso del corte volvería a cruzar. */
    @Transactional(readOnly = true)
    public List<ErrorDeReproceso> reprocesables(long corteId) {
        return errores.reprocesables(corteId).stream()
                .map(error -> new ErrorDeReproceso(error.id(), error.transaccionId()))
                .toList();
    }

    /** Al lanzar el reproceso, en su transacción (TRX-03): sus errores pasan a {@code EN_REPROCESO}. */
    @Transactional
    public void pasarAReproceso(List<ErrorDeReproceso> alcance, long usuarioId, long corridaId) {
        errores.pasarAReproceso(alcance.stream().map(ErrorDeReproceso::id).toList());
        alcance.forEach(error -> auditoria.registrar(
                usuarioId, "ERROR_REPROCESADO", TABLA, error.id(), Map.of("corrida_id", Long.toString(corridaId))));
    }

    /** Los errores de un corte que tiene en curso su reproceso. */
    @Transactional(readOnly = true)
    public List<ErrorDeReproceso> enReproceso(long corteId) {
        return errores.enReproceso(corteId).stream()
                .map(error -> new ErrorDeReproceso(error.id(), error.transaccionId()))
                .toList();
    }

    /** Los vales que cruzaron en el reproceso resuelven su error con su cruce (RF-044 p. 4), en el bloque. */
    @Transactional
    public List<Long> resolverPorCruce(List<CruceDelVale> cruces, long usuarioId) {
        return errores.resolverPorCruce(
                cruces.stream()
                        .map(cruce -> new ResolucionPorCruce(cruce.voucherId(), cruce.cruceId()))
                        .toList(),
                usuarioId,
                ahora());
    }

    /** Los que siguen sin cruzar vuelven a la bandeja, con su motivo de ahora y un intento más, en el bloque. */
    @Transactional
    public void reabrir(List<ErrorDelVoucher> bloque) {
        errores.reabrir(
                bloque.stream()
                        .map(error -> new Reclasificacion(
                                error.voucherId(), error.motivo().name(), error.detalle(), candidatos(error)))
                        .toList(),
                ahora());
    }

    /** Un reproceso que falla, o lo que quedó sin clasificar, vuelve a la bandeja como estaba. */
    @Transactional
    public int liberarReproceso(long corteId) {
        return errores.liberarReproceso(corteId);
    }

    /**
     * Los errores abiertos de los vales de archivos anulados quedan descartados, cada uno en la auditoría como si lo
     * hubiera descartado quien anuló el archivo (AP-321).
     *
     * @return cuántos se descartaron
     */
    @Transactional
    public int descartarDeArchivosAnulados(List<Long> archivos, String justificacion, long usuarioId) {
        List<Long> descartados = errores.descartarDeArchivos(archivos, justificacion, usuarioId, ahora());
        descartados.forEach(errorId -> auditoria.registrar(
                usuarioId, "ERROR_DESCARTADO", TABLA, errorId, Map.of("justificacion", justificacion)));
        return descartados.size();
    }

    private Optional<String> descartarUno(long errorId, String justificacion, long usuarioId) {
        Optional<String> estado = errores.descartar(errorId, justificacion, usuarioId, ahora());
        estado.ifPresent(nuevo -> auditoria.registrar(
                usuarioId, "ERROR_DESCARTADO", TABLA, errorId, Map.of("justificacion", justificacion)));
        return estado;
    }

    /**
     * Declara sobrante el vale del error (RF-046; AP-225): el sobrante queda registrado con el texto de RB-23, el error
     * resuelto como sobrante y el vale como sobrante. Vacío si algo cambió entretanto: la transacción se deshace.
     */
    private Optional<String> derivarUno(long errorId, long usuarioId) {
        ErrorConciliacionRepository.ErrorFila error = errores.porId(errorId).orElseThrow();
        ValeDelSobrante vale =
                vouchers.paraSobrante(List.of(error.transaccionId())).get(error.transaccionId());
        String texto = textoContable(vale).orElseThrow();
        long sobranteId = sobrantes.insertar(new SobranteNuevo(
                vale.id(), errorId, vale.bancoId(), texto, vale.valor().valor()));
        if (!errores.resolverComoSobrante(errorId, usuarioId, ahora())
                || estados.declararSobrante(List.of(vale.id())) != 1) {
            return Optional.empty();
        }
        auditoria.registrar(
                usuarioId,
                "SOBRANTE_DERIVADO",
                "sobrantes",
                sobranteId,
                Map.of("error_id", Long.toString(errorId), "texto", texto));
        return Optional.of("RESUELTO_SOBRANTE");
    }

    /**
     * El texto contable del sobrante con la plantilla del pack de su liquidador (RB-23;
     * {@code contabilizacion.sobrantes.texto_transaccion.template}): la regla vive en el pack, no en el código.
     */
    private Optional<String> textoContable(ValeDelSobrante vale) {
        Map<String, String> valores = new HashMap<>();
        valores.put("numero_liquidacion", vale.numeroLiquidacion());
        valores.put("lote", vale.lote());
        valores.put("referencia", vale.referencia());
        valores.put("fecha_vale", vale.fecha().toString());
        valores.put("autorizacion", vale.autorizacion());
        return catalogos
                .codigoDeBanco(vale.bancoId())
                .flatMap(packs::packDe)
                .flatMap(pack -> pack.pack().plantillaDelTextoDeSobrante())
                .map(plantilla -> TextoDeSobrante.de(plantilla, valores));
    }

    /** Por qué el vale del error no se puede declarar sobrante: VF-28, o que no esté sin cuadrar. */
    private Optional<String> noDerivable(long errorId) {
        ErrorConciliacionRepository.ErrorFila error = errores.porId(errorId).orElseThrow();
        ValeDelSobrante vale =
                vouchers.paraSobrante(List.of(error.transaccionId())).get(error.transaccionId());
        if (vale == null || !"NO_CUADRADA".equals(vale.estado())) {
            return Optional.of("Solo un vale sin cuadrar se declara sobrante; este está "
                    + (vale == null ? "sin datos" : vale.estado()));
        }
        if (textoContable(vale).isEmpty()) {
            return Optional.of("El pack del liquidador no define el texto contable del sobrante (RB-23)");
        }
        VerificacionDeSobrante.Verificacion comprobada = verificacion
                .verificar(Map.of(
                        error.transaccionId(),
                        Optional.ofNullable(error.candidatos()).orElse("[]")))
                .get(error.transaccionId());
        return comprobada.pasa()
                ? Optional.empty()
                : Optional.of("No pasa la verificación del sobrante (VF-28): " + comprobada.queFalla());
    }

    /**
     * Lo que se comprueba antes de conciliar una partida en varias líneas: las premisas de AP-364 otra vez, con los datos
     * de ahora. El problema, si lo hay, va en palabras de la analista.
     */
    private record VariasLineas(Optional<String> problema, ValeDelSobrante vale, List<LineaDeCobro> lineas, long pack) {

        static VariasLineas no(String problema) {
            return new VariasLineas(Optional.of(problema), null, List.of(), 0);
        }
    }

    private VariasLineas comprobarVariasLineas(long errorId) {
        ErrorConciliacionRepository.ErrorFila error = errores.porId(errorId).orElseThrow();
        if (!MOTIVO_VARIAS_LINEAS.equals(error.motivo())) {
            return VariasLineas.no("Solo un error de «Partida en varias líneas» se concilia con sus líneas");
        }
        ValeDelSobrante vale =
                vouchers.paraSobrante(List.of(error.transaccionId())).get(error.transaccionId());
        if (vale == null || !"NO_CUADRADA".equals(vale.estado())) {
            return VariasLineas.no(
                    "Solo se concilia un vale sin cuadrar; este está " + (vale == null ? "sin datos" : vale.estado()));
        }
        List<Long> ids = new ArrayList<>();
        JSON.readTree(Optional.ofNullable(error.candidatos()).orElse("[]"))
                .forEach(candidata -> ids.add(candidata.path("partida_erp_id").asLong()));
        List<LineaDeCobro> lineas = ingesta.lineasDeCobro(ids);
        if (ids.size() < 2 || lineas.size() != ids.size()) {
            return VariasLineas.no("El error no tiene sus líneas del ERP completas: reprocese el corte");
        }
        if (lineas.stream().anyMatch(linea -> !linea.vigente())) {
            return VariasLineas.no("Se cargó un reporte del ERP más reciente: reprocese el corte antes de conciliarlo");
        }
        if (lineas.stream().anyMatch(linea -> !linea.identidadUnica())) {
            return VariasLineas.no("Una de las líneas está repetida en el reporte del ERP: no se suma");
        }
        if (lineas.stream().anyMatch(linea -> linea.valor().compareTo(vale.valor()) == 0)) {
            return VariasLineas.no("Una de las líneas tiene el importe del vale: no es una partida en varias líneas");
        }
        Money suma = lineas.stream().map(LineaDeCobro::valor).reduce(Money.CERO, Money::mas);
        if (suma.compareTo(vale.valor()) != 0) {
            return VariasLineas.no(
                    "Las líneas suman " + suma + " y el vale " + vale.valor() + ": no cuadran al centavo");
        }
        Optional<Long> pack =
                catalogos.codigoDeBanco(vale.bancoId()).flatMap(packs::packDe).map(PackDesplegado::bankPackId);
        if (pack.isEmpty()) {
            return VariasLineas.no("El liquidador del vale no tiene un pack habilitado");
        }
        return new VariasLineas(Optional.empty(), vale, lineas, pack.get());
    }

    /**
     * Concilia el vale del error con sus varias líneas (AP-364): un cruce manual confirmado por cada línea, el vale
     * conciliado y el error resuelto con su justificación. Vacío si algo cambió entretanto: la transacción se deshace.
     *
     * @throws DuplicateKeyException si una línea se cruzó con otro vale entretanto (RB-33)
     */
    private Optional<String> conciliarVariasLineasUno(long errorId, String justificacion, long usuarioId) {
        VariasLineas comprobadas = comprobarVariasLineas(errorId);
        if (comprobadas.problema().isPresent()) {
            return Optional.empty();
        }
        long valeId = comprobadas.vale().id();
        OffsetDateTime ahora = ahora();
        List<Long> creados = cruces.cruzarVariasLineas(
                valeId,
                comprobadas.lineas().stream()
                        .map(linea -> new LineaACruzar(linea.id(), linea.identidadHash()))
                        .toList(),
                comprobadas.pack(),
                usuarioId,
                ahora);
        if (estados.conciliarErrores(List.of(valeId)) != 1) {
            return Optional.empty();
        }
        Optional<String> estado =
                errores.resolverConVariasLineas(errorId, creados.getFirst(), justificacion, usuarioId, ahora);
        if (estado.isEmpty()) {
            return Optional.empty();
        }
        for (int i = 0; i < creados.size(); i++) {
            auditoria.registrar(
                    usuarioId,
                    "MATCH_CONFIRMADO",
                    "matches",
                    creados.get(i),
                    Map.of(
                            "transaccion_id", Long.toString(valeId),
                            "partida_erp_id",
                                    Long.toString(comprobadas.lineas().get(i).id()),
                            "regla", CruceService.REGLA_VARIAS_LINEAS,
                            "error_id", Long.toString(errorId)));
        }
        auditoria.registrar(
                usuarioId,
                "ERROR_CONCILIADO_VARIAS_LINEAS",
                TABLA,
                errorId,
                Map.of(
                        "justificacion", justificacion,
                        "lineas", Integer.toString(creados.size()),
                        "matches", creados.stream().map(String::valueOf).collect(Collectors.joining(","))));
        return estado;
    }

    /** Lo que se comprueba antes de aceptar una diferencia de valor (AP-367), con los datos de ahora. */
    private record Diferencia(Optional<String> problema, ValeDelSobrante vale, LineaDeCobro linea, long pack) {

        static Diferencia no(String problema) {
            return new Diferencia(Optional.of(problema), null, null, 0);
        }
    }

    private Diferencia comprobarDiferencia(long errorId) {
        ErrorConciliacionRepository.ErrorFila error = errores.porId(errorId).orElseThrow();
        if (!MOTIVO_DIFERENCIA.equals(error.motivo())) {
            return Diferencia.no("Solo se acepta la diferencia de un error de «Diferencia de valor»");
        }
        ValeDelSobrante vale =
                vouchers.paraSobrante(List.of(error.transaccionId())).get(error.transaccionId());
        if (vale == null || !"NO_CUADRADA".equals(vale.estado())) {
            return Diferencia.no(
                    "Solo se concilia un vale sin cuadrar; este está " + (vale == null ? "sin datos" : vale.estado()));
        }
        List<Long> ids = new ArrayList<>();
        JSON.readTree(Optional.ofNullable(error.candidatos()).orElse("[]"))
                .forEach(candidata -> ids.add(candidata.path("partida_erp_id").asLong()));
        List<LineaDeCobro> lineas = ingesta.lineasDeCobro(ids);
        if (ids.size() != 1 || lineas.size() != 1) {
            return Diferencia.no("El error no tiene una sola cuenta por cobrar: reprocese el corte");
        }
        LineaDeCobro linea = lineas.getFirst();
        if (!linea.vigente()) {
            return Diferencia.no("Se cargó un reporte del ERP más reciente: reprocese el corte antes de aceptarla");
        }
        if (!linea.identidadUnica()) {
            return Diferencia.no("La cuenta por cobrar está repetida en el reporte del ERP");
        }
        if (linea.valor().compareTo(vale.valor()) == 0) {
            return Diferencia.no("El vale y la cuenta por cobrar ya tienen el mismo importe: reprocese el corte");
        }
        Optional<Long> pack =
                catalogos.codigoDeBanco(vale.bancoId()).flatMap(packs::packDe).map(PackDesplegado::bankPackId);
        if (pack.isEmpty()) {
            return Diferencia.no("El liquidador del vale no tiene un pack habilitado");
        }
        return new Diferencia(Optional.empty(), vale, linea, pack.get());
    }

    /**
     * Acepta la diferencia de valor de un error (AP-367): un cruce manual confirmado con la diferencia y el importe que va
     * al ERP, el vale conciliado y el error resuelto con su justificación. Vacío si algo cambió entretanto: la
     * transacción se deshace.
     *
     * @throws DuplicateKeyException si la cuenta por cobrar se cruzó con otro vale entretanto (RB-33)
     */
    private Optional<String> aceptarDiferenciaUno(
            long errorId, String justificacion, ImporteAlErp importe, long usuarioId) {
        Diferencia comprobada = comprobarDiferencia(errorId);
        if (comprobada.problema().isPresent()) {
            return Optional.empty();
        }
        long valeId = comprobada.vale().id();
        LineaDeCobro linea = comprobada.linea();
        Money diferencia = comprobada.vale().valor().menos(linea.valor());
        OffsetDateTime ahora = ahora();
        long cruce = cruces.aceptarConDiferencia(
                valeId,
                new LineaACruzar(linea.id(), linea.identidadHash()),
                diferencia,
                importe == ImporteAlErp.CXC,
                comprobada.pack(),
                usuarioId,
                ahora);
        if (estados.conciliarErrores(List.of(valeId)) != 1) {
            return Optional.empty();
        }
        Optional<String> estado =
                errores.resolverConCruceManual(errorId, MOTIVO_DIFERENCIA, cruce, justificacion, usuarioId, ahora);
        if (estado.isEmpty()) {
            return Optional.empty();
        }
        auditoria.registrar(
                usuarioId,
                "MATCH_CONFIRMADO",
                "matches",
                cruce,
                Map.of(
                        "transaccion_id", Long.toString(valeId),
                        "partida_erp_id", Long.toString(linea.id()),
                        "regla",
                                importe == ImporteAlErp.CXC
                                        ? CruceService.REGLA_DIFERENCIA_IMPORTE_DE_AX
                                        : CruceService.REGLA_DIFERENCIA_IMPORTE_DEL_VALE,
                        "error_id", Long.toString(errorId)));
        auditoria.registrar(
                usuarioId,
                "ERROR_AJUSTE_ACEPTADO",
                TABLA,
                errorId,
                Map.of(
                        "justificacion", justificacion,
                        "diferencia", diferencia.toString(),
                        "importe_al_erp", importe.name(),
                        "match", Long.toString(cruce)));
        return estado;
    }

    private Optional<String> investigarUno(long errorId, long asignadoA, long usuarioId) {
        Optional<String> estado = errores.investigar(errorId, asignadoA);
        estado.ifPresent(nuevo -> auditoria.registrar(
                usuarioId, "ERROR_EN_INVESTIGACION", TABLA, errorId, Map.of("asignado_a", Long.toString(asignadoA))));
        return estado;
    }

    /** Por qué un error no se puede tratar ahora, si es el caso. */
    private Optional<String> noTratable(long errorId) {
        Optional<Long> corteId = errores.corteDe(errorId);
        if (corteId.isEmpty()) {
            return Optional.of("No existe el error " + errorId);
        }
        boolean cerrado = cortes.porId(corteId.get())
                .map(corte -> CORTE_CERRADO.equals(corte.estado()))
                .orElse(false);
        if (cerrado) {
            return Optional.of("El corte " + corteId.get() + " está cerrado: solo se consulta");
        }
        return errores.porId(errorId)
                .map(ErrorConciliacionRepository.ErrorFila::estado)
                .filter(estado -> !"ABIERTO".equals(estado) && !"EN_INVESTIGACION".equals(estado))
                .map(estado -> "El error está " + estado + ": ya no se puede tratar");
    }

    private OffsetDateTime ahora() {
        return reloj.ahora().atOffset(ZoneOffset.UTC);
    }

    private static Map<Accion, String> noDisponibles() {
        Map<Accion, String> motivos = new EnumMap<>(Accion.class);
        motivos.put(Accion.RECLASIFICAR, "Falta definir qué asiento contable implica reclasificar a otro banco");
        // AP-262 y AP-273: los datos recibidos no se corrigen en la solución
        motivos.put(
                Accion.CORREGIR_VOUCHER,
                "Los datos recibidos no se corrigen aquí: corrija el dato en el ERP, cargue el reporte nuevo y reprocese");
        return Map.copyOf(motivos);
    }

    private static String candidatos(ErrorDelVoucher error) {
        if (error.candidatos().isEmpty()) {
            return null;
        }
        ArrayNode candidatos = JSON.createArrayNode();
        error.candidatos()
                .forEach(partida -> candidatos
                        .addObject()
                        .put("partida_erp_id", partida.id())
                        .put("identidad_hash", partida.identidadHash()));
        return candidatos.toString();
    }
}
