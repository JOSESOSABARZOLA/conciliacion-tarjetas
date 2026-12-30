package com.veris.conciliacion.batch.aplicacion.exportacion;

import static com.veris.conciliacion.batch.excel.LibroDeSalida.TipoDeColumna.ENTERO;
import static com.veris.conciliacion.batch.excel.LibroDeSalida.TipoDeColumna.FECHA;
import static com.veris.conciliacion.batch.excel.LibroDeSalida.TipoDeColumna.IMPORTE;
import static com.veris.conciliacion.batch.excel.LibroDeSalida.TipoDeColumna.TEXTO;

import com.veris.conciliacion.batch.aplicacion.auditoria.AuditoriaService;
import com.veris.conciliacion.batch.aplicacion.catalogos.CatalogoQueryService;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService.UltimaCorrida;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService.UltimaDelCorte;
import com.veris.conciliacion.batch.aplicacion.corte.CorteQueryService;
import com.veris.conciliacion.batch.aplicacion.corte.CorteQueryService.CorteDeBanco;
import com.veris.conciliacion.batch.aplicacion.cruce.CrucePropuestoService;
import com.veris.conciliacion.batch.aplicacion.cruce.CruceService;
import com.veris.conciliacion.batch.aplicacion.cruce.ObservacionDelCruce;
import com.veris.conciliacion.batch.aplicacion.exportacion.ExportacionNoValida.Motivo;
import com.veris.conciliacion.batch.aplicacion.ingesta.TextosDelReporteQueryService;
import com.veris.conciliacion.batch.aplicacion.parametros.BankPackQueryService;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService;
import com.veris.conciliacion.batch.excel.LibroDeSalida;
import com.veris.conciliacion.batch.excel.LibroDeSalida.Hoja;
import com.veris.conciliacion.batch.excel.LibroDeSalida.Presentacion;
import com.veris.conciliacion.batch.excel.LibroDeSalida.TipoDeColumna;
import com.veris.conciliacion.batch.persistencia.exportacion.ArchivosDeRechazadosRepository;
import com.veris.conciliacion.batch.persistencia.exportacion.ArchivosDeRechazadosRepository.CuentaConciliadaFila;
import com.veris.conciliacion.batch.persistencia.exportacion.ArchivosDeRechazadosRepository.CuentaPorCobrarFila;
import com.veris.conciliacion.batch.persistencia.exportacion.ArchivosDeRechazadosRepository.Recuento;
import com.veris.conciliacion.batch.persistencia.exportacion.ArchivosDeRechazadosRepository.ValeSinConciliarFila;
import com.veris.conciliacion.core.calculation.CatalogoDeCausales;
import com.veris.conciliacion.core.canonical.Money;
import com.veris.conciliacion.core.matching.CausaDeRechazo;
import com.veris.conciliacion.core.matching.ClasificadorDeRechazos;
import com.veris.conciliacion.core.matching.ClasificadorDeRechazos.Clasificado;
import com.veris.conciliacion.core.matching.ClasificadorDeRechazos.CuentaSinConciliar;
import com.veris.conciliacion.core.matching.ClasificadorDeRechazos.ValeSinConciliar;
import com.veris.conciliacion.core.puertos.Reloj;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collector;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Los archivos con lo que no se concilió con las cuentas por cobrar (OPA-088, OPA-089; AP-401), los vales rechazados del
 * banco y las cuentas por cobrar pendientes de AX, y el de las que sí se conciliaron (OPA-091; AP-492). Se generan al
 * momento, cuando la última corrida terminó bien y nadie tiene cruces propuestos por decidir, y no se guardan; la descarga
 * queda en la auditoría. La causa de cada registro se decide después del cruce y solo informa.
 */
@Service
public class ArchivosDeRechazadosService {

    private static final Logger LOG = LoggerFactory.getLogger(ArchivosDeRechazadosService.class);

    static final String SIN_REGISTRO_BANCO = "SIN_REGISTRO_BANCO";

    private static final String TABLA = "cortes";
    private static final String DESCARGADO = "EXPORTABLE_DESCARGADO";
    private static final String ERR = "ERR";
    private static final String FIN = "FIN";
    /** Una cuenta por cobrar sin conciliar no tiene nota de crédito. */
    private static final String SIN_NOTA_DE_CREDITO = "0";

    private static final String SEPARADOR = ";";
    private static final String COMPLETADA = "COMPLETADA";
    private static final DateTimeFormatter FECHA_EN_NUMERO = DateTimeFormatter.BASIC_ISO_DATE;
    private static final DateTimeFormatter FECHA_Y_HORA = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private static final Map<String, TipoDeColumna> COLUMNAS_DEL_BANCO = columnas(
            "recap", TEXTO,
            "vale", TEXTO,
            "tarjeta", TEXTO,
            "valorConsumo", IMPORTE,
            "compPago2", TEXTO,
            "fechaVale", ENTERO,
            "fechaPago", ENTERO,
            "fechaValeAjustada", FECHA,
            "fechaPagoAjustada", FECHA,
            "comision", IMPORTE,
            "neto", IMPORTE,
            "comision2", IMPORTE,
            "retIva", IMPORTE,
            "retFte", IMPORTE,
            "total", IMPORTE,
            "novedadesConciliacion", TEXTO,
            "estadoConciliacion", TEXTO,
            "causaRechazo", TEXTO,
            "asientoAxRelacionado", TEXTO,
            "valorAxRelacionado", IMPORTE,
            "diferenciaValor", IMPORTE,
            "diferenciaDias", ENTERO);

    private static final Map<String, TipoDeColumna> COLUMNAS_DE_AX = columnas(
            "notaCredito", ENTERO,
            "numeroLote", TEXTO,
            "numeroVoucher", TEXTO,
            "asiento", TEXTO,
            "perfilAsientoContable", TEXTO,
            "monedaImporte", IMPORTE,
            "fechaVencimiento", FECHA,
            "departamento", TEXTO,
            "textoTransicion", TEXTO,
            "importeLiquidar", IMPORTE,
            "textoTransaccion2", TEXTO,
            "formaPago", TEXTO,
            "cuenta", TEXTO,
            "aprobadoPor", TEXTO,
            "fecha", FECHA,
            "novedadesConciliacion", TEXTO,
            "estadoConciliacion", TEXTO,
            "causaRechazo", TEXTO,
            "valeBancoRelacionado", TEXTO,
            "diasAntiguedad", ENTERO);

    /** Las 17 de la pestaña «Funciones AX» del proceso anterior, en su orden (AP-492). */
    private static final Map<String, TipoDeColumna> COLUMNAS_DE_AX_PROCESADAS = columnas(
            // Los 5 dígitos de la liquidación: como texto no pierden sus ceros a la izquierda
            "notaCredito", TEXTO,
            "numeroLote", TEXTO,
            "numeroVoucher", TEXTO,
            "asiento", TEXTO,
            "perfilAsientoContable", TEXTO,
            "monedaImporte", IMPORTE,
            "fechaVencimiento", FECHA,
            "departamento", TEXTO,
            "textoTransicion", TEXTO,
            "importeLiquidar", IMPORTE,
            "textoTransaccion2", TEXTO,
            "formaPago", TEXTO,
            "cuenta", TEXTO,
            "aprobadoPor", TEXTO,
            "fecha", FECHA,
            "novedadesConciliacion", TEXTO,
            "estadoConciliacion", TEXTO);

    private static final Map<String, TipoDeColumna> COLUMNAS_DEL_RESUMEN =
            columnas("Dato", TEXTO, "Cantidad", ENTERO, "Importe", IMPORTE, "Detalle", TEXTO);

    private static final Map<CausaDeRechazo, String> SIGNIFICADOS = new EnumMap<>(Map.of(
            CausaDeRechazo.RECHAZO_LIQUIDADOR, "El liquidador rechazó el vale: no entra en el cruce",
            CausaDeRechazo.FORMULA_INCUMPLIDA,
                    "Las cifras del vale no cumplen las fórmulas del liquidador: no entra en el cruce",
            CausaDeRechazo.AMBIGUO, "Más de un registro con el mismo lote, vale, valor y fecha",
            CausaDeRechazo.SOLO_FECHA, "El mismo lote, vale y valor, con otra fecha",
            CausaDeRechazo.COBRO_DIVIDIDO, "Varias líneas del ERP que juntas suman el valor del banco",
            CausaDeRechazo.VALOR_DISTINTO, "El mismo lote y vale, con otro valor",
            CausaDeRechazo.VALE_DISTINTO, "El mismo lote, valor y fecha, con otro vale: posible vale mal digitado",
            CausaDeRechazo.SIN_REGISTRO_AX, "Ninguna de las anteriores"));

    private final ArchivosDeRechazadosRepository repositorio;
    private final CorteQueryService cortes;
    private final CorridaQueryService corridas;
    private final VoucherQueryService vouchers;
    private final TextosDelReporteQueryService textos;
    private final CatalogoQueryService catalogos;
    private final BankPackQueryService packs;
    private final AuditoriaService auditoria;
    private final Reloj reloj;

    public ArchivosDeRechazadosService(
            ArchivosDeRechazadosRepository repositorio,
            CorteQueryService cortes,
            CorridaQueryService corridas,
            VoucherQueryService vouchers,
            TextosDelReporteQueryService textos,
            CatalogoQueryService catalogos,
            BankPackQueryService packs,
            AuditoriaService auditoria,
            Reloj reloj) {
        this.repositorio = repositorio;
        this.cortes = cortes;
        this.corridas = corridas;
        this.vouchers = vouchers;
        this.textos = textos;
        this.catalogos = catalogos;
        this.packs = packs;
        this.auditoria = auditoria;
        this.reloj = reloj;
    }

    /** Un archivo, listo para descargar. */
    public record Descarga(String nombre, byte[] contenido) {}

    /** Una comprobación: lo que hay contra lo que suman sus partes. */
    record Control(String nombre, boolean cumple, String detalle) {

        static Control de(String nombre, Recuento total, String partes, Recuento... sumandos) {
            long cantidad =
                    Arrays.stream(sumandos).mapToLong(Recuento::cantidad).sum();
            BigDecimal monto = Arrays.stream(sumandos).map(Recuento::monto).reduce(BigDecimal.ZERO, BigDecimal::add);
            boolean cumple = total.cantidad() == cantidad && total.monto().compareTo(monto) == 0;
            return new Control(
                    nombre,
                    cumple,
                    "Hay " + total.cantidad() + " por " + total.monto().toPlainString() + "; " + partes + " suman "
                            + cantidad + " por " + monto.toPlainString());
        }
    }

    /** Lo que llevan los dos archivos de una corrida. */
    private record Ejecucion(
            long corridaId,
            CorteDeBanco corte,
            Map<Long, ValeSinConciliarFila> vales,
            Map<Long, CuentaPorCobrarFila> cuentas,
            List<Clasificado> clasificados,
            Recuento enEspera,
            List<Control> controles) {}

    private record LoteYVale(String lote, String voucher) {}

    /** Un grupo del resumen: cuántos registros y cuánto suman. */
    private record Grupo(long cantidad, Money monto) {
        private static final Grupo VACIO = new Grupo(0, Money.CERO);

        private Grupo mas(Money otro) {
            return new Grupo(cantidad + 1, monto.mas(otro));
        }

        private Grupo mas(Grupo otro) {
            return new Grupo(cantidad + otro.cantidad, monto.mas(otro.monto));
        }
    }

    /**
     * Los vales del banco que no se conciliaron, con su causa y lo que hay parecido en AX.
     *
     * @throws ExportacionNoValida si el corte no existe o todavía no está listo
     */
    @Transactional
    public Descarga rechazadosDelBanco(long corteId, long usuarioId) {
        Ejecucion ejecucion = ejecucion(corteId);
        Optional<CatalogoDeCausales> causales = catalogos
                .codigoDeBanco(ejecucion.corte().bancoId())
                .flatMap(packs::packDe)
                .flatMap(pack -> pack.pack().catalogoDeCausales());
        List<List<String>> filas = ejecucion.clasificados().stream()
                .map(clasificado -> filaDelBanco(clasificado, ejecucion, causales))
                .toList();
        Map<String, Grupo> porCausa = new LinkedHashMap<>();
        for (CausaDeRechazo causa : CausaDeRechazo.values()) {
            porCausa.put(causa.name(), Grupo.VACIO);
        }
        ejecucion
                .clasificados()
                .forEach(clasificado -> porCausa.computeIfPresent(
                        clasificado.causa().name(),
                        (causa, grupo) -> grupo.mas(clasificado.vale().valor())));
        List<List<String>> resumen = resumen(ejecucion, "Vales rechazados", porCausa);
        resumen.add(fila(
                "En espera del banco",
                ejecucion.enEspera(),
                "El pago de su liquidación no estaba confirmado en esta corrida: no son rechazados"));
        return descarga(
                "Rechazados_Banco_" + ejecucion.corridaId(),
                List.of(hoja("Rechazados", COLUMNAS_DEL_BANCO, filas), hojaDelResumen(resumen, ejecucion.controles())),
                ejecucion,
                usuarioId);
    }

    /**
     * Las cuentas por cobrar de la corrida que no se conciliaron, con el vale rechazado que las explica si lo hay. Lleva
     * los textos de la transacción y quién la aprobó, que el motor no guarda: se leen del original (AP-401).
     *
     * @throws ExportacionNoValida si el corte no existe o todavía no está listo
     */
    @Transactional
    public Descarga pendientesDeAx(long corteId, long usuarioId) {
        Ejecucion ejecucion = ejecucion(corteId);
        Optional<Map<Integer, Map<String, String>>> originales = textos.textos(
                repositorio.cargaDeLaCorrida(ejecucion.corridaId()),
                ejecucion.cuentas().values().stream()
                        .map(CuentaPorCobrarFila::linea)
                        .collect(Collectors.toSet()));
        Map<Long, List<Clasificado>> valesDeLaCuenta = new HashMap<>();
        for (Clasificado clasificado : ejecucion.clasificados()) {
            clasificado
                    .relacionadas()
                    .forEach(cuenta -> valesDeLaCuenta
                            .computeIfAbsent(cuenta.id(), id -> new ArrayList<>())
                            .add(clasificado));
        }
        Map<LoteYVale, Long> enEspera = repositorio.enEspera(corteId).stream()
                .collect(Collectors.groupingBy(
                        vale -> new LoteYVale(vale.lote(), vale.voucher()), Collectors.counting()));

        List<List<String>> filas = new ArrayList<>();
        Map<String, Grupo> porCausa = new LinkedHashMap<>();
        for (CausaDeRechazo causa : CausaDeRechazo.values()) {
            porCausa.put(causa.name(), Grupo.VACIO);
        }
        porCausa.put(SIN_REGISTRO_BANCO, Grupo.VACIO);
        for (CuentaPorCobrarFila cuenta : ejecucion.cuentas().values()) {
            List<Clasificado> vales = valesDeLaCuenta.getOrDefault(cuenta.id(), List.of());
            String causa = vales.stream()
                    .map(Clasificado::causa)
                    .min(Comparator.naturalOrder())
                    .map(CausaDeRechazo::name)
                    .orElse(SIN_REGISTRO_BANCO);
            boolean espera = vales.isEmpty() && enEspera.containsKey(new LoteYVale(cuenta.lote(), cuenta.voucher()));
            Map<String, String> original = originales.orElse(Map.of()).getOrDefault(cuenta.linea(), Map.of());
            filas.add(filaDeAx(cuenta, causa, vales, espera, original, ejecucion.corte()));
            porCausa.computeIfPresent(causa, (nombre, grupo) -> grupo.mas(Money.exacto(cuenta.valor())));
        }
        List<List<String>> resumen = resumen(ejecucion, "Cuentas por cobrar pendientes", porCausa);
        if (originales.isEmpty()) {
            resumen.add(avisoSinOriginal());
        }
        return descarga(
                "FuncionesAx_Con_Error_" + ejecucion.corridaId(),
                List.of(hoja("Pendientes", COLUMNAS_DE_AX, filas), hojaDelResumen(resumen, ejecucion.controles())),
                ejecucion,
                usuarioId);
    }

    /**
     * Las cuentas por cobrar que se conciliaron con los vales del corte, con el vale y la regla de su cruce (AP-492). Sale
     * cuando salen los otros dos, y lleva los mismos textos del original.
     *
     * @throws ExportacionNoValida si el corte no existe o todavía no está listo
     */
    @Transactional
    public Descarga procesadosDeAx(long corteId, long usuarioId) {
        CorteDeBanco corte = corte(corteId);
        long corridaId = corridaLista(corteId);
        List<CuentaConciliadaFila> cuentas = repositorio.cuentasConciliadasDelCorte(corteId);
        // Un corte que se concilió más de una vez puede tener cruces con líneas de cargas distintas
        Map<Long, Optional<Map<Integer, Map<String, String>>>> originales = new HashMap<>();
        cuentas.stream()
                .collect(Collectors.groupingBy(
                        CuentaConciliadaFila::cargaId,
                        Collectors.mapping(conciliada -> conciliada.cuenta().linea(), Collectors.toSet())))
                .forEach((carga, lineas) -> originales.put(carga, textos.textos(carga, lineas)));

        List<List<String>> filas = new ArrayList<>();
        Map<String, Grupo> porRegla = new TreeMap<>();
        Map<Long, BigDecimal> vales = new HashMap<>();
        for (CuentaConciliadaFila conciliada : cuentas) {
            CuentaPorCobrarFila cuenta = conciliada.cuenta();
            Map<String, String> original =
                    originales.get(conciliada.cargaId()).orElse(Map.of()).getOrDefault(cuenta.linea(), Map.of());
            filas.add(columnasDeAx(cuenta, conciliada.liquidacion5d(), original, novedad(conciliada), FIN));
            porRegla.merge(
                    reglaDelCruce(conciliada),
                    Grupo.VACIO.mas(Money.exacto(cuenta.valor())),
                    (uno, otro) -> uno.mas(otro));
            vales.put(conciliada.valeId(), conciliada.valorDelVale());
        }
        Recuento delArchivo =
                new Recuento(vales.size(), vales.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add));
        Control control = Control.de(
                "Vales conciliados del corte",
                repositorio.valesConciliados(corteId),
                "los de este archivo",
                delArchivo);
        if (!control.cumple()) {
            LOG.error(
                    "ALERTA: en el archivo de procesados de AX de la corrida {} no cuadra el control «{}». {}",
                    corridaId,
                    control.nombre(),
                    control.detalle());
        }

        List<List<String>> resumen = datosDeLaCorrida(corte, corridaId);
        resumen.add(fila(
                "Cuentas por cobrar procesadas",
                porRegla.values().stream().reduce(Grupo.VACIO, Grupo::mas),
                "Todas las reglas"));
        porRegla.forEach((regla, grupo) -> resumen.add(fila(regla, grupo, null)));
        resumen.add(fila("Vales del banco", delArchivo, "Los que cruzaron con esas cuentas por cobrar"));
        if (originales.values().stream().anyMatch(Optional::isEmpty)) {
            resumen.add(avisoSinOriginal());
        }
        return descarga(
                "FuncionesAx_Procesados_" + corridaId,
                List.of(
                        hoja("Procesados", COLUMNAS_DE_AX_PROCESADAS, filas),
                        hojaDelResumen(resumen, List.of(control))),
                corteId,
                corridaId,
                List.of(control),
                usuarioId);
    }

    private static String novedad(CuentaConciliadaFila conciliada) {
        return "Cruzada con el vale del banco lote " + conciliada.loteDelVale() + " vale " + conciliada.voucherDelVale()
                + ". " + reglaDelCruce(conciliada);
    }

    /**
     * La regla y cómo se cruzó, para leerlo sin conocer las del pack: con una misma regla, unos cruces son exactos y otros
     * los confirma una persona (AP-402).
     */
    private static String reglaDelCruce(CuentaConciliadaFila conciliada) {
        String como = switch (conciliada.regla()) {
            case CruceService.REGLA_VARIAS_LINEAS -> "varias líneas del ERP que juntas suman el vale";
            case CruceService.REGLA_DIFERENCIA_IMPORTE_DEL_VALE, CruceService.REGLA_DIFERENCIA_IMPORTE_DE_AX ->
                "una persona aceptó la diferencia de valor";
            case CrucePropuestoService.REGLA_DE_LA_ELECCION -> "una persona eligió la cuenta por cobrar";
            default ->
                switch (conciliada.tipo()) {
                    case "EXACTO" ->
                        conciliada.otraAutorizacion() ? ObservacionDelCruce.SIN_NUMEROS : "igualdad exacta";
                    case "DEBIL" -> "cruce propuesto que confirmó una persona";
                    default -> "cruce hecho por una persona";
                };
        };
        return "Regla " + conciliada.regla() + ": " + como;
    }

    private static List<String> avisoSinOriginal() {
        return Arrays.asList(
                "Aviso",
                null,
                null,
                "No se pudo leer el reporte original: textoTransicion, textoTransaccion2 y aprobadoPor van vacías");
    }

    private CorteDeBanco corte(long corteId) {
        return cortes.porId(corteId)
                .orElseThrow(() -> new ExportacionNoValida(Motivo.CORTE_INEXISTENTE, "No existe el corte " + corteId));
    }

    private Ejecucion ejecucion(long corteId) {
        CorteDeBanco corte = corte(corteId);
        long corridaId = corridaLista(corteId);
        Map<Long, ValeSinConciliarFila> vales =
                repositorio.valesSinConciliar(corteId).stream().collect(enOrden(ValeSinConciliarFila::id));
        long carga = repositorio.cargaDeLaCorrida(corridaId);
        Map<Long, CuentaPorCobrarFila> cuentas =
                repositorio.cuentasSinConciliar(carga).stream().collect(enOrden(CuentaPorCobrarFila::id));
        List<Clasificado> clasificados = ClasificadorDeRechazos.clasificar(
                vales.values().stream()
                        .map(vale -> new ValeSinConciliar(
                                vale.id(),
                                vale.lote(),
                                vale.voucher(),
                                Money.exacto(vale.valor()),
                                vale.fecha(),
                                fueraDelCruce(vale)))
                        .toList(),
                cuentas.values().stream()
                        .map(cuenta -> new CuentaSinConciliar(
                                cuenta.id(),
                                cuenta.lote(),
                                cuenta.voucher(),
                                Money.exacto(cuenta.valor()),
                                cuenta.fechaRegistro()))
                        .toList());
        Recuento enEspera = repositorio.valesEnEspera(corteId);
        List<Control> controles =
                controles(corteId, carga, vales.values().stream().toList(), cuentas, enEspera);
        controles.stream()
                .filter(control -> !control.cumple())
                .forEach(control -> LOG.error(
                        "ALERTA: en los archivos de rechazados de la corrida {} no cuadra el control «{}». {}",
                        corridaId,
                        control.nombre(),
                        control.detalle()));
        return new Ejecucion(corridaId, corte, vales, cuentas, clasificados, enEspera, controles);
    }

    /** La conciliación que se descarga: la última del corte, terminada bien y sin cruces propuestos por decidir. */
    long corridaLista(long corteId) {
        if (corridas.hayEnEjecucion(corteId)) {
            throw new ExportacionNoValida(
                    Motivo.CORRIDA_EN_CURSO, "El corte tiene una corrida en curso: espere a que termine");
        }
        boolean ultimaBien = corridas.ultimaDelCorte(corteId)
                .map(UltimaDelCorte::estado)
                .filter(COMPLETADA::equals)
                .isPresent();
        Optional<UltimaCorrida> conciliacion = corridas.ultimaCompletada(corteId);
        if (!ultimaBien || conciliacion.isEmpty() || !corridas.etapas(corteId).conciliada()) {
            throw new ExportacionNoValida(
                    Motivo.SIN_CORRIDA_COMPLETADA,
                    "Los archivos se generan después de conciliar el corte con las cuentas por cobrar, cuando la última"
                            + " corrida termina bien");
        }
        long porConfirmar = vouchers.propuestasDebilesDelCorte(corteId);
        if (porConfirmar > 0) {
            throw new ExportacionNoValida(
                    Motivo.CRUCES_POR_CONFIRMAR,
                    "Hay " + porConfirmar
                            + " cruces propuestos por confirmar o rechazar: los archivos se generan después");
        }
        return conciliacion.get().id();
    }

    private static Optional<CausaDeRechazo> fueraDelCruce(ValeSinConciliarFila vale) {
        if (vale.esRechazo()) {
            return Optional.of(CausaDeRechazo.RECHAZO_LIQUIDADOR);
        }
        return vale.incumpleFormulas() ? Optional.of(CausaDeRechazo.FORMULA_INCUMPLIDA) : Optional.empty();
    }

    private List<Control> controles(
            long corteId,
            long carga,
            List<ValeSinConciliarFila> vales,
            Map<Long, CuentaPorCobrarFila> cuentas,
            Recuento enEspera) {
        long enLosDos =
                vales.stream().filter(ValeSinConciliarFila::conCruceConfirmado).count();
        return List.of(
                Control.de(
                        "Vales del banco",
                        repositorio.valesDelCorte(corteId),
                        "conciliados, rechazados y en espera",
                        repositorio.valesConciliados(corteId),
                        recuento(vales, ValeSinConciliarFila::valor),
                        enEspera),
                Control.de(
                        "Cuentas por cobrar del ERP",
                        repositorio.cuentasDeLaCarga(carga),
                        "conciliadas y pendientes",
                        repositorio.cuentasConciliadas(carga),
                        recuento(cuentas.values().stream().toList(), CuentaPorCobrarFila::valor)),
                new Control(
                        "Ningún vale conciliado y rechazado a la vez",
                        enLosDos == 0,
                        enLosDos + " vales rechazados con un cruce confirmado"));
    }

    private static <T> Recuento recuento(List<T> filas, Function<T, BigDecimal> valor) {
        return new Recuento(filas.size(), filas.stream().map(valor).reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    private static List<String> filaDelBanco(
            Clasificado clasificado, Ejecucion ejecucion, Optional<CatalogoDeCausales> causales) {
        ValeSinConciliarFila vale = ejecucion.vales().get(clasificado.vale().id());
        String valor = texto(vale.valor());
        return Arrays.asList(
                vale.lote(),
                vale.voucher(),
                vale.marca(),
                valor,
                vale.liquidacion5d(),
                enNumero(vale.fecha()),
                enNumero(vale.fechaPago()),
                texto(vale.fecha()),
                texto(vale.fechaPago()),
                // El liquidador no manda otra comisión además de la que descuenta, que es comision2
                null,
                texto(vale.neto()),
                texto(vale.comision()),
                texto(vale.retencionIva()),
                texto(vale.retencionRenta()),
                valor,
                novedad(clasificado, vale, causales),
                ERR,
                clasificado.causa().name(),
                clasificado.relacionadas().stream()
                        .map(cuenta -> ejecucion.cuentas().get(cuenta.id()).asiento())
                        .filter(Objects::nonNull)
                        .distinct()
                        .collect(Collectors.joining(SEPARADOR)),
                clasificado.valorRelacionado().toString(),
                clasificado.vale().valor().menos(clasificado.valorRelacionado()).toString(),
                diasHastaLaMasCercana(clasificado).map(String::valueOf).orElse(null));
    }

    private static List<String> filaDeAx(
            CuentaPorCobrarFila cuenta,
            String causa,
            List<Clasificado> vales,
            boolean espera,
            Map<String, String> original,
            CorteDeBanco corte) {
        String propio = "lote " + cuenta.lote() + " vale " + cuenta.voucher();
        String relacionados = vales.stream()
                .map(clasificado -> "lote " + clasificado.vale().lote() + " vale "
                        + clasificado.vale().voucher())
                .distinct()
                .collect(Collectors.joining(SEPARADOR + " "));
        String novedad;
        if (espera) {
            novedad = "Su vale está en el archivo del banco y espera que se confirme el pago de su liquidación";
        } else if (vales.isEmpty()) {
            novedad = "Ningún vale rechazado del banco en este corte corresponde a este registro";
        } else {
            CausaDeRechazo delVale = CausaDeRechazo.valueOf(causa);
            novedad = "Relacionado con el vale rechazado del banco " + relacionados + ". "
                    + (delVale == CausaDeRechazo.SIN_REGISTRO_AX
                            ? "Es igual, pero el cruce propuesto no se confirmó"
                            : SIGNIFICADOS.get(delVale));
        }
        List<String> fila = new ArrayList<>(columnasDeAx(cuenta, SIN_NOTA_DE_CREDITO, original, novedad, ERR));
        fila.add(causa);
        fila.add(espera ? propio : relacionados.isEmpty() ? null : relacionados);
        fila.add(
                cuenta.fechaVencimiento() == null
                        ? null
                        : String.valueOf(ChronoUnit.DAYS.between(cuenta.fechaVencimiento(), corte.fechaHasta())));
        return fila;
    }

    /** Las 17 columnas que llevan los dos archivos de cuentas por cobrar. */
    private static List<String> columnasDeAx(
            CuentaPorCobrarFila cuenta,
            String notaDeCredito,
            Map<String, String> original,
            String novedad,
            String estado) {
        return Arrays.asList(
                notaDeCredito,
                cuenta.lote(),
                cuenta.voucher(),
                cuenta.asiento(),
                cuenta.perfil(),
                sinBlanco(cuenta.monedaImporte()),
                texto(cuenta.fechaVencimiento()),
                cuenta.departamento(),
                sinBlanco(original.get(TextosDelReporteQueryService.TEXTO_DE_LA_TRANSACCION)),
                texto(cuenta.valor()),
                sinBlanco(original.get(TextosDelReporteQueryService.TEXTO_DE_LA_TRANSACCION_2)),
                cuenta.formaPago(),
                cuenta.cuenta(),
                sinBlanco(original.get(TextosDelReporteQueryService.APROBADO_POR)),
                sinBlanco(cuenta.fecha()),
                novedad,
                estado);
    }

    /** Lo que le pasó al vale, para leerlo sin conocer las causas. */
    static String novedad(Clasificado clasificado, ValeSinConciliarFila vale, Optional<CatalogoDeCausales> causales) {
        List<CuentaSinConciliar> cuentas = clasificado.relacionadas();
        String explicacion = switch (clasificado.causa()) {
            case RECHAZO_LIQUIDADOR ->
                "El liquidador rechazó el vale. Causal " + Objects.toString(vale.causal(), "sin código") + ": "
                        + ReporteBancoService.descripcionDeLaCausal(vale.causal(), causales);
            case FORMULA_INCUMPLIDA ->
                "Las cifras del vale no cumplen las fórmulas del liquidador: no entró en el cruce con el ERP";
            case AMBIGUO ->
                clasificado.igualesEnElBanco() > 1
                        ? "El banco envió " + clasificado.igualesEnElBanco()
                                + " vales con el mismo lote, vale, valor y fecha. En el ERP hay " + cuentas.size()
                                + " relacionados"
                        : "El ERP tiene " + cuentas.size() + " registros con el mismo lote, vale, valor y fecha";
            case SOLO_FECHA ->
                "El ERP tiene el mismo lote, vale y valor con otra fecha: " + fechas(cuentas) + ". El banco dice "
                        + vale.fecha();
            case COBRO_DIVIDIDO ->
                "Cobro dividido: el ERP tiene " + cuentas.size() + " registros del mismo lote y vale que suman "
                        + clasificado.valorRelacionado() + ", el valor del banco";
            case VALOR_DISTINTO ->
                "El ERP tiene el mismo lote y vale por " + clasificado.valorRelacionado() + " en " + cuentas.size()
                        + (cuentas.size() == 1 ? " registro" : " registros") + ". El banco dice "
                        + clasificado.vale().valor();
            case VALE_DISTINTO ->
                "Posible vale mal digitado: el ERP tiene el mismo lote, valor y fecha con el vale "
                        + cuentas.stream()
                                .map(CuentaSinConciliar::voucher)
                                .distinct()
                                .collect(Collectors.joining(", "));
            case SIN_REGISTRO_AX ->
                clasificado.hayUnaIgual()
                        ? "El ERP tiene un registro con el mismo lote, vale, valor y fecha, pero el cruce propuesto"
                                + " no se confirmó"
                        : "El ERP no tiene ningún registro pendiente que corresponda a este vale";
        };
        return explicacion
                + switch (vale.estado()) {
                    case "SOBRANTE" -> ". El vale se derivó a sobrantes";
                    case "PENDIENTE_LEGITIMA" -> ". El vale está marcado como pendiente legítimo";
                    default -> "";
                };
    }

    private static String fechas(List<CuentaSinConciliar> cuentas) {
        return cuentas.stream()
                .map(CuentaSinConciliar::fecha)
                .map(String::valueOf)
                .distinct()
                .collect(Collectors.joining(", "));
    }

    /** Los días desde la fecha del vale hasta la del registro relacionado más cercano; negativos si es anterior. */
    private static Optional<Long> diasHastaLaMasCercana(Clasificado clasificado) {
        LocalDate delVale = clasificado.vale().fecha();
        return clasificado.relacionadas().stream()
                .map(CuentaSinConciliar::fecha)
                .filter(Objects::nonNull)
                .map(fecha -> ChronoUnit.DAYS.between(delVale, fecha))
                .min(Comparator.comparingLong(Math::abs));
    }

    private List<List<String>> resumen(Ejecucion ejecucion, String titulo, Map<String, Grupo> porCausa) {
        List<List<String>> filas = datosDeLaCorrida(ejecucion.corte(), ejecucion.corridaId());
        Grupo total = porCausa.values().stream().reduce(Grupo.VACIO, Grupo::mas);
        filas.add(fila(titulo, total, "Todas las causas"));
        porCausa.forEach((causa, grupo) -> filas.add(fila(
                causa,
                grupo,
                SIN_REGISTRO_BANCO.equals(causa)
                        ? "Ningún vale rechazado del banco le corresponde"
                        : SIGNIFICADOS.get(CausaDeRechazo.valueOf(causa)))));
        return filas;
    }

    /** Lo primero de todo resumen: de qué corte y de qué corrida es, y cuándo se generó. */
    private List<List<String>> datosDeLaCorrida(CorteDeBanco corte, long corridaId) {
        List<List<String>> filas = new ArrayList<>();
        filas.add(Arrays.asList("Corte", null, null, corte.fechaDesde() + " a " + corte.fechaHasta()));
        filas.add(Arrays.asList("Corrida", null, null, String.valueOf(corridaId)));
        filas.add(Arrays.asList(
                "Generado el",
                null,
                null,
                reloj.ahora().atZone(Reloj.ZONA_NEGOCIO).format(FECHA_Y_HORA)));
        return filas;
    }

    private static List<String> fila(String dato, Grupo grupo, String detalle) {
        return Arrays.asList(
                dato, String.valueOf(grupo.cantidad()), grupo.monto().toString(), detalle);
    }

    private static List<String> fila(String dato, Recuento recuento, String detalle) {
        return Arrays.asList(dato, String.valueOf(recuento.cantidad()), texto(recuento.monto()), detalle);
    }

    private static Hoja hojaDelResumen(List<List<String>> filas, List<Control> controles) {
        for (Control control : controles) {
            filas.add(Arrays.asList(
                    "Control: " + control.nombre(),
                    null,
                    null,
                    (control.cumple() ? "Cuadra. " : "NO CUADRA. ") + control.detalle()));
        }
        return hoja("Resumen", COLUMNAS_DEL_RESUMEN, filas, Presentacion.FICHA);
    }

    private Descarga descarga(String nombre, List<Hoja> hojas, Ejecucion ejecucion, long usuarioId) {
        return descarga(nombre, hojas, ejecucion.corte().id(), ejecucion.corridaId(), ejecucion.controles(), usuarioId);
    }

    private Descarga descarga(
            String nombre, List<Hoja> hojas, long corteId, long corridaId, List<Control> controles, long usuarioId) {
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        try {
            LibroDeSalida.escribir(hojas, salida);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        auditoria.registrar(
                usuarioId,
                DESCARGADO,
                TABLA,
                corteId,
                Map.of(
                        "reporte",
                        nombre,
                        "corrida_id",
                        String.valueOf(corridaId),
                        "filas",
                        String.valueOf(hojas.getFirst().filas().size()),
                        "controles",
                        controles.stream().allMatch(Control::cumple) ? "cuadran" : "no cuadran"));
        return new Descarga(nombre + ".xlsx", salida.toByteArray());
    }

    private static Hoja hoja(String nombre, Map<String, TipoDeColumna> columnas, List<List<String>> filas) {
        return hoja(nombre, columnas, filas, Presentacion.LISTA);
    }

    private static Hoja hoja(
            String nombre, Map<String, TipoDeColumna> columnas, List<List<String>> filas, Presentacion presentacion) {
        return new Hoja(nombre, List.copyOf(columnas.keySet()), filas, List.copyOf(columnas.values()), presentacion);
    }

    /** Cada encabezado con su tipo, en su orden. */
    private static Map<String, TipoDeColumna> columnas(Object... pares) {
        Map<String, TipoDeColumna> columnas = new LinkedHashMap<>();
        for (int n = 0; n < pares.length; n += 2) {
            columnas.put((String) pares[n], (TipoDeColumna) pares[n + 1]);
        }
        return columnas;
    }

    private static <T> Collector<T, ?, Map<Long, T>> enOrden(Function<T, Long> id) {
        return Collectors.toMap(id, Function.identity(), (uno, otro) -> uno, LinkedHashMap::new);
    }

    /** Una columna que el reporte trae vacía queda vacía, no como un texto en blanco. */
    private static String sinBlanco(String texto) {
        return texto == null || texto.isBlank() ? null : texto;
    }

    private static String enNumero(LocalDate fecha) {
        return fecha == null ? null : fecha.format(FECHA_EN_NUMERO);
    }

    private static String texto(LocalDate fecha) {
        return fecha == null ? null : fecha.toString();
    }

    private static String texto(BigDecimal importe) {
        return importe == null ? null : importe.toPlainString();
    }
}
