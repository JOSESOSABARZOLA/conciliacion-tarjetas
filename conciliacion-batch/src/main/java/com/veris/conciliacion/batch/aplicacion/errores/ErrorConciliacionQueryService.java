package com.veris.conciliacion.batch.aplicacion.errores;

import com.veris.conciliacion.batch.aplicacion.catalogos.CatalogoQueryService;
import com.veris.conciliacion.batch.aplicacion.cruce.CruceQueryService;
import com.veris.conciliacion.batch.aplicacion.errores.CausaDeErrorQueryService.CausaDelError;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService.VoucherDeCorrida;
import com.veris.conciliacion.batch.persistencia.errores.ErrorConciliacionRepository;
import com.veris.conciliacion.batch.persistencia.errores.ErrorConciliacionRepository.ErrorFila;
import com.veris.conciliacion.batch.persistencia.errores.ErrorConciliacionRepository.Pendiente;
import com.veris.conciliacion.core.canonical.Money;
import com.veris.conciliacion.core.matching.CausaDeRechazo;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Consultas de los errores de conciliación (CMP-EXC). Solo lee. */
@Service
public class ErrorConciliacionQueryService {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    /** Cuántos ids van en cada consulta: el controlador de PostgreSQL admite 32.767 parámetros por sentencia. */
    private static final int IDS_POR_CONSULTA = 1_000;

    private static final String GENERICA = "Investigue el error y descártelo con su justificación si no lo es";

    /**
     * Qué hacer con cada motivo (CUI-11), provisional (AP-223): solo nombra las acciones disponibles y dice cuándo la
     * sugerida aún no lo está.
     */
    private static final Map<String, String> ACCION_SUGERIDA = Map.of(
            "SIN_REGISTRO",
            "Pida a caja el registro que falta en el ERP, cargue el reporte nuevo y reprocese. Si no existe en"
                    + " ningún banco, derive a sobrante",
            "OTRO_BANCO",
            "Confirme en qué banco se registró; reclasificar a otro banco aún no está disponible",
            "VOUCHER_MAL_DIGITADO",
            "Compare fecha, valor y autorización con el ERP. Si el dato está mal, corríjalo en el ERP, cargue el reporte"
                    + " nuevo y reprocese",
            "COLISION",
            "Busque en el ERP las cuentas por cobrar con el lote y el número del vale. Si una está repetida o no"
                    + " corresponde, corríjala en el ERP, cargue el reporte nuevo y reprocese. Elegir una desde el"
                    + " panel todavía no está disponible",
            "DIF_VALOR_CENTAVOS",
            "Compare el importe del vale con el del ERP. Si el del ERP está mal, corríjalo allí, cargue el reporte"
                    + " nuevo y reprocese. Si la diferencia es correcta, acéptela: elija qué importe va al ERP y"
                    + " justifíquelo",
            "PARTIDA_EN_VARIAS_LINEAS",
            "Revise sus líneas en el rastro. Si son el mismo cobro registrado en varias líneas, concílielo con ellas y"
                    + " justifique la decisión; si no, corríjalas en el ERP, cargue el reporte nuevo y reprocese",
            "RECHAZO_BANCO",
            "Gestione la recuperación con el liquidador y descarte el error con su justificación",
            "SOBRANTE_CANDIDATO",
            "Agote la búsqueda y, si no hay cuenta por cobrar en ningún banco, derive a sobrante",
            "FORMULA_INCUMPLIDA",
            "Revise las cifras del vale con el liquidador: el motor no lo cruza con el ERP ni lo reprocesa. Descarte el"
                    + " error con su justificación cuando sepa qué pasó");

    private final ErrorConciliacionRepository errores;
    private final VoucherQueryService vouchers;
    private final IngestaQueryService ingesta;
    private final CatalogoQueryService catalogos;
    private final UsuarioQueryService usuarios;
    private final CruceQueryService cruces;
    private final VerificacionDeSobrante verificacion;
    private final CausaDeErrorQueryService causas;

    public ErrorConciliacionQueryService(
            ErrorConciliacionRepository errores,
            VoucherQueryService vouchers,
            IngestaQueryService ingesta,
            CatalogoQueryService catalogos,
            UsuarioQueryService usuarios,
            CruceQueryService cruces,
            VerificacionDeSobrante verificacion,
            CausaDeErrorQueryService causas) {
        this.errores = errores;
        this.vouchers = vouchers;
        this.ingesta = ingesta;
        this.catalogos = catalogos;
        this.usuarios = usuarios;
        this.cruces = cruces;
        this.verificacion = verificacion;
        this.causas = causas;
    }

    /** Qué hacer con un error de un motivo, provisional (AP-223). */
    public static String accionSugerida(String motivo) {
        return ACCION_SUGERIDA.getOrDefault(motivo, GENERICA);
    }

    @Transactional(readOnly = true)
    public long abiertosDelCorte(long corteId) {
        return errores.abiertosDelCorte(corteId);
    }

    /**
     * Lo que suman ahora los vales de los errores abiertos del corte, con el criterio del {@link #resumen}: el valor del
     * vale de cada error pendiente (AP-375). Resolver un error lo baja sin otra corrida.
     */
    @Transactional(readOnly = true)
    public Money montoAbiertosDelCorte(long corteId) {
        List<Pendiente> pendientes = errores.pendientes(corteId);
        Map<Long, Money> valores = valoresDeLosVales(
                pendientes.stream().map(Pendiente::transaccionId).distinct().toList());
        return pendientes.stream()
                .map(pendiente -> valores.getOrDefault(pendiente.transaccionId(), Money.CERO))
                .reduce(Money.CERO, Money::mas);
    }

    /**
     * Los errores pendientes de un motivo: cuántos y por cuánto, según el valor de sus vales, y qué hacer.
     *
     * @param causas cuántos hay de cada causa, en un motivo que las distingue («Sin registro»); si no, vacía (AP-405)
     */
    public record PorMotivo(
            String motivo, String etiqueta, long cantidad, Money monto, String accionSugerida, List<PorCausa> causas) {}

    public record PorCausa(String causa, String etiqueta, long cantidad) {}

    /** Los errores de un corte, pendientes por motivo (CA-036-02). */
    public record ResumenDeErrores(long pendientes, long resueltos, List<PorMotivo> porMotivo) {}

    @Transactional(readOnly = true)
    public ResumenDeErrores resumen(long corteId) {
        ErrorConciliacionRepository.Recuentos recuentos = errores.recuentos(corteId);
        List<Pendiente> pendientes = errores.pendientes(corteId);
        Map<Long, Money> valores = valoresDeLosVales(
                pendientes.stream().map(Pendiente::transaccionId).distinct().toList());
        Map<String, Long> cantidades = new LinkedHashMap<>();
        Map<String, Money> montos = new HashMap<>();
        for (Pendiente pendiente : pendientes) {
            cantidades.merge(pendiente.motivo(), 1L, Long::sum);
            montos.merge(pendiente.motivo(), valores.getOrDefault(pendiente.transaccionId(), Money.CERO), Money::mas);
        }
        Map<String, String> etiquetas = catalogos.etiquetasDeMotivos();
        List<PorMotivo> porMotivo = new ArrayList<>();
        cantidades.forEach((motivo, cantidad) -> porMotivo.add(new PorMotivo(
                motivo,
                etiquetas.getOrDefault(motivo, motivo),
                cantidad,
                montos.get(motivo),
                accionSugerida(motivo),
                CausaDeErrorQueryService.SIN_REGISTRO.equals(motivo) ? porCausa(corteId, pendientes) : List.of())));
        return new ResumenDeErrores(recuentos.pendientes(), recuentos.resueltos(), porMotivo);
    }

    /** Cuántos errores sin registro hay de cada causa, en el orden de las reglas (AP-405). */
    private List<PorCausa> porCausa(long corteId, List<Pendiente> pendientes) {
        Map<CausaDeRechazo, Long> cantidades = new EnumMap<>(CausaDeRechazo.class);
        causas.causas(
                        corteId,
                        pendientes.stream()
                                .filter(pendiente -> CausaDeErrorQueryService.SIN_REGISTRO.equals(pendiente.motivo()))
                                .map(Pendiente::transaccionId)
                                .toList())
                .values()
                .forEach(causa -> cantidades.merge(causa.causa(), 1L, Long::sum));
        return cantidades.entrySet().stream()
                .map(causa -> new PorCausa(
                        causa.getKey().name(), CausaDeErrorQueryService.etiqueta(causa.getKey()), causa.getValue()))
                .toList();
    }

    /**
     * Un error de la bandeja. El valor en el ERP y la diferencia solo se conocen cuando el error tiene una única cuenta
     * por cobrar candidata, como la diferencia de valor; en una partida en varias líneas, el valor es la suma de sus
     * líneas (AP-364).
     *
     * @param causa por qué no tiene registro, si es un error «Sin registro» que sigue en la bandeja (AP-405)
     */
    public record ErrorDeLaBandeja(
            long id,
            long transaccionId,
            String voucher,
            String lote,
            String autorizacion,
            Money valorBanco,
            Money valorErp,
            Money diferencia,
            String motivo,
            String etiqueta,
            String detalle,
            String estado,
            String queHacer,
            List<String> accionesDisponibles,
            Optional<Asignado> asignadoA,
            Optional<Long> corridaResolucionId,
            Optional<CausaDelError> causa) {}

    /** A quién se asignó la investigación de un error. */
    public record Asignado(long id, String nombre) {}

    /** Un error, como en la bandeja (para responder a quien lo trató). */
    @Transactional(readOnly = true)
    public Optional<ErrorDeLaBandeja> porId(long errorId) {
        return errores.porId(errorId)
                .map(fila -> deLaBandeja(
                                List.of(fila), causasDe(errores.corteDe(errorId).orElseThrow(), List.of(fila)))
                        .getFirst());
    }

    /** Una página de la bandeja, al estilo de Spring Data. */
    public record PaginaDeErrores(
            List<ErrorDeLaBandeja> contenido, int pagina, int tamano, long totalElementos, int totalPaginas) {}

    /** Los errores de un corte, opcionalmente de un motivo y un estado, por páginas y en orden de id. */
    @Transactional(readOnly = true)
    public PaginaDeErrores bandeja(long corteId, String motivo, String estado, int pagina, int tamano) {
        List<ErrorFila> filas = errores.pagina(corteId, motivo, estado, (long) pagina * tamano, tamano);
        return pagina(
                deLaBandeja(filas, causasDe(corteId, filas)), errores.contar(corteId, motivo, estado), pagina, tamano);
    }

    private static PaginaDeErrores pagina(List<ErrorDeLaBandeja> contenido, long total, int pagina, int tamano) {
        int totalPaginas = tamano == 0 ? 0 : (int) ((total + tamano - 1) / tamano);
        return new PaginaDeErrores(contenido, pagina, tamano, total, totalPaginas);
    }

    private Map<Long, CausaDelError> causasDe(long corteId, List<ErrorFila> filas) {
        return causas.causas(
                corteId,
                filas.stream()
                        .filter(fila -> CausaDeErrorQueryService.aplica(fila.motivo(), fila.estado()))
                        .map(ErrorFila::transaccionId)
                        .toList());
    }

    /**
     * Todos los errores de un corte, en orden de id, por páginas (para el exportable de errores). Van sin su causa, que el
     * exportable no lleva (AP-405).
     */
    @Transactional(readOnly = true)
    public List<ErrorDeLaBandeja> todosDelCorte(long corteId) {
        List<ErrorDeLaBandeja> todos = new ArrayList<>();
        List<ErrorFila> filas;
        long desde = 0;
        do {
            filas = errores.pagina(corteId, null, null, desde, IDS_POR_CONSULTA);
            todos.addAll(deLaBandeja(filas, Map.of()));
            desde += filas.size();
        } while (filas.size() == IDS_POR_CONSULTA);
        return todos;
    }

    /** Lo de otros dueños se pide una vez por página: vales, cuentas por cobrar, usuarios y cruces. */
    private List<ErrorDeLaBandeja> deLaBandeja(List<ErrorFila> filas, Map<Long, CausaDelError> causaDelVale) {
        Map<Long, VoucherDeCorrida> delVoucher = new HashMap<>();
        vouchers.porIds(filas.stream().map(ErrorFila::transaccionId).toList())
                .forEach(voucher -> delVoucher.put(voucher.id(), voucher));
        Map<Long, Long> candidataUnica = new HashMap<>();
        filas.forEach(
                fila -> candidataUnica(fila.candidatos()).ifPresent(partida -> candidataUnica.put(fila.id(), partida)));
        // La partida en varias líneas muestra en AX la suma de sus líneas (AP-364)
        Map<Long, List<Long>> lineasDelError = new HashMap<>();
        filas.stream()
                .filter(fila -> ErrorConciliacionService.MOTIVO_VARIAS_LINEAS.equals(fila.motivo()))
                .forEach(fila -> lineasDelError.put(fila.id(), todasLasCandidatas(fila.candidatos())));
        List<Long> conValor = new ArrayList<>(candidataUnica.values());
        lineasDelError.values().forEach(conValor::addAll);
        Map<Long, Money> valoresErp = ingesta.valoresDePartidas(conValor);
        Map<String, String> etiquetas = catalogos.etiquetasDeMotivos();
        Map<Long, String> nombres = usuarios.nombres(filas.stream()
                .map(ErrorFila::asignadoA)
                .filter(Objects::nonNull)
                .distinct()
                .toList());
        Map<Long, Long> corridaDelCruce = cruces.corridaDeCadaCruce(filas.stream()
                .map(ErrorFila::resueltoMatchId)
                .filter(Objects::nonNull)
                .toList());
        Map<Long, String> candidatosDeTratables = new HashMap<>();
        filas.stream()
                .filter(fila -> tratable(fila.estado()))
                .filter(fila -> delVoucher.containsKey(fila.transaccionId())
                        && "NO_CUADRADA"
                                .equals(delVoucher.get(fila.transaccionId()).estado()))
                .forEach(fila -> candidatosDeTratables.put(
                        fila.transaccionId(),
                        Optional.ofNullable(fila.candidatos()).orElse("[]")));
        Map<Long, VerificacionDeSobrante.Verificacion> verificadas = verificacion.verificar(candidatosDeTratables);
        List<ErrorDeLaBandeja> contenido = new ArrayList<>();
        for (ErrorFila fila : filas) {
            VoucherDeCorrida voucher = delVoucher.get(fila.transaccionId());
            boolean derivable = Optional.ofNullable(verificadas.get(fila.transaccionId()))
                    .map(VerificacionDeSobrante.Verificacion::pasa)
                    .orElse(false);
            Money valorBanco = voucher == null ? null : voucher.valor();
            Money valorErp = lineasDelError.containsKey(fila.id())
                    ? suma(lineasDelError.get(fila.id()), valoresErp)
                    : candidataUnica.containsKey(fila.id()) ? valoresErp.get(candidataUnica.get(fila.id())) : null;
            contenido.add(new ErrorDeLaBandeja(
                    fila.id(),
                    fila.transaccionId(),
                    voucher == null ? null : voucher.llaves().get("voucher"),
                    voucher == null ? null : voucher.llaves().get("lote"),
                    voucher == null ? null : voucher.llaves().get("autorizacion"),
                    valorBanco,
                    valorErp,
                    valorBanco == null || valorErp == null ? null : valorBanco.menos(valorErp),
                    fila.motivo(),
                    etiquetas.getOrDefault(fila.motivo(), fila.motivo()),
                    fila.detalle(),
                    fila.estado(),
                    accionSugerida(fila.motivo()),
                    tratable(fila.estado())
                            ? ErrorConciliacionService.disponibles(derivable, fila.motivo()).stream()
                                    .map(Enum::name)
                                    .toList()
                            : List.of(),
                    Optional.ofNullable(fila.asignadoA())
                            .map(id -> new Asignado(id, nombres.getOrDefault(id, "Usuario " + id))),
                    Optional.ofNullable(fila.resueltoMatchId()).map(corridaDelCruce::get),
                    CausaDeErrorQueryService.aplica(fila.motivo(), fila.estado())
                            ? Optional.ofNullable(causaDelVale.get(fila.transaccionId()))
                            : Optional.empty()));
        }
        return contenido;
    }

    static boolean tratable(String estado) {
        return "ABIERTO".equals(estado) || "EN_INVESTIGACION".equals(estado);
    }

    private static Optional<Long> candidataUnica(String candidatos) {
        if (candidatos == null) {
            return Optional.empty();
        }
        JsonNode lista = JSON.readTree(candidatos);
        return lista.size() == 1
                ? Optional.of(lista.get(0).path("partida_erp_id").asLong())
                : Optional.empty();
    }

    private static List<Long> todasLasCandidatas(String candidatos) {
        List<Long> ids = new ArrayList<>();
        if (candidatos != null) {
            JSON.readTree(candidatos)
                    .forEach(candidata ->
                            ids.add(candidata.path("partida_erp_id").asLong()));
        }
        return ids;
    }

    /** La suma de las líneas, o nada si falta el valor de alguna. */
    private static Money suma(List<Long> lineas, Map<Long, Money> valores) {
        if (lineas.isEmpty() || !valores.keySet().containsAll(lineas)) {
            return null;
        }
        return lineas.stream().map(valores::get).reduce(Money.CERO, Money::mas);
    }

    private Map<Long, Money> valoresDeLosVales(List<Long> ids) {
        Map<Long, Money> valores = new HashMap<>();
        enTrozos(ids, trozo -> vouchers.porIds(trozo).forEach(voucher -> valores.put(voucher.id(), voucher.valor())));
        return valores;
    }

    private static <T> void enTrozos(List<T> elementos, Consumer<List<T>> accion) {
        for (int desde = 0; desde < elementos.size(); desde += IDS_POR_CONSULTA) {
            accion.accept(elementos.subList(desde, Math.min(desde + IDS_POR_CONSULTA, elementos.size())));
        }
    }
}
