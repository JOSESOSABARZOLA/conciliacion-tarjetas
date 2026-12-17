package com.veris.conciliacion.batch.aplicacion.estadocuenta;

import com.veris.conciliacion.batch.aplicacion.auditoria.AuditoriaService;
import com.veris.conciliacion.batch.aplicacion.catalogos.CatalogoQueryService;
import com.veris.conciliacion.batch.aplicacion.corte.CorteQueryService;
import com.veris.conciliacion.batch.aplicacion.corte.CorteQueryService.CorteDeBanco;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.FechaDePago;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.LineaDeLiquidacion;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.MovimientosDelLibro;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.Resultado;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.Semaforo;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.Totales;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.Vista;
import com.veris.conciliacion.batch.aplicacion.exportacion.ReporteBancoService;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService.MovimientoBancario;
import com.veris.conciliacion.batch.aplicacion.ingesta.LecturaDeExcel;
import com.veris.conciliacion.batch.aplicacion.parametros.BankPackQueryService;
import com.veris.conciliacion.batch.aplicacion.parametros.PackDesplegado;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService.SumasDeLiquidacion;
import com.veris.conciliacion.batch.excel.LibroDeSalida;
import com.veris.conciliacion.batch.excel.LibroDeSalida.ColorDeColumna;
import com.veris.conciliacion.batch.excel.LibroDeSalida.Hoja;
import com.veris.conciliacion.batch.excel.LibroDeSalida.Presentacion;
import com.veris.conciliacion.batch.excel.LibroDeSalida.TipoDeColumna;
import com.veris.conciliacion.batch.persistencia.estadocuenta.LibroDeCuadreRepository;
import com.veris.conciliacion.batch.persistencia.estadocuenta.LibroDeCuadreRepository.ValeDelLibro;
import com.veris.conciliacion.core.calculation.CatalogoDeCausales;
import com.veris.conciliacion.core.calculation.Formula;
import com.veris.conciliacion.core.calculation.VerificacionDeFormulas;
import com.veris.conciliacion.core.canonical.CamposCanonicos;
import com.veris.conciliacion.core.canonical.Money;
import com.veris.conciliacion.core.pack.LayoutDelPack;
import com.veris.conciliacion.core.pack.LayoutDelPack.CampoDelLayout;
import com.veris.conciliacion.core.parsing.LecturaNoValida;
import com.veris.conciliacion.core.parsing.Normalizer;
import com.veris.conciliacion.core.puertos.EvaluadorExpresiones;
import com.veris.conciliacion.core.puertos.Reloj;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * El libro de cuadre de un corte (OPA-084; AP-286): el trabajo que hoy hace a mano la analista, en un Excel generado al
 * momento con lo que tiene el motor. Lleva la base normalizada con sus cálculos, los rechazados aparte, la tabla dinámica
 * por liquidación con su acreditación, el estado de cuenta con los 5 dígitos de cada concepto, el control total y cómo
 * se calcula cada columna. Las cifras de la tabla dinámica y del control son las de la vista del estado de cuenta
 * (SCR-011): el libro y el panel nunca se contradicen. Los importes van como números (D-L1), sin fórmulas (D-L2). No se
 * guarda; la descarga queda en la auditoría (D-L4).
 */
@Service
public class LibroDeCuadreService {

    private static final String TABLA = "cortes";
    private static final String DESCARGADO = "EXPORTABLE_DESCARGADO";
    private static final String IGNORAR = "ignorar";

    /** Los nombres con que la analista busca cada columna en su cuadre (AP-398). */
    private static final String T_VALE = "T. VALE";

    private static final String BANCO = "BANCO";
    private static final String FECHA_DE_PAGO = "Fecha de Pago";
    private static final String MARCA = "Marca";
    private static final String VALOR_PAGO = "valor_pago";
    private static final String IVA = "iva";
    private static final String RENTA = "retencion_renta";
    private static final Map<String, String> NOMBRES_DE_LA_ANALISTA =
            Map.of(VALOR_PAGO, "Total Neto Vale", IVA, "Ret Iva", RENTA, "Ret IRF");
    private static final String DECIMAL = "decimal";
    private static final String SI = "Sí";
    private static final String CREDITO = "CREDITO";
    private static final DateTimeFormatter FECHA_Y_HORA = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final TypeReference<Map<String, String>> TEXTOS = new TypeReference<>() {};

    /** Los nombres de los estados del vale (EST-01) como los ve la analista. */
    static final Map<String, String> ESTADOS_DEL_VALE = Map.of(
            "NORMALIZADA", "Normalizado",
            "PROPUESTA_DEBIL", "Cruce por confirmar",
            "NO_CUADRADA", "Con error",
            "PENDIENTE_LEGITIMA", "Pendiente legítimo",
            "CONCILIADA", "Conciliado",
            "SOBRANTE", "Sobrante",
            "EXPORTADA", "Exportado",
            "CONTABILIZADA", "Contabilizado",
            "RECHAZADA", "Rechazado");

    /** Los resultados frente al estado de cuenta, con los nombres del panel (SCR-011). */
    static final Map<Resultado, String> RESULTADOS = new EnumMap<>(Map.of(
            Resultado.PROPUESTA, "Por confirmar",
            Resultado.CONFIRMADA, "Conciliada con el banco",
            Resultado.CONFIRMADA_CON_DIFERENCIA, "Conciliada con diferencia",
            Resultado.RECHAZADA, "Rechazada: el crédito no es su pago",
            Resultado.POR_CRUZAR, "Por cruzar",
            Resultado.CON_DIFERENCIA, "Con otro monto",
            Resultado.COLISION, "Varias acreditaciones",
            Resultado.SIN_ACREDITACION, "Sin acreditación",
            Resultado.PENDIENTE_LEGITIMO, "Pendiente legítimo"));

    private static final Map<Semaforo, String> COLORES = new EnumMap<>(Map.of(
            Semaforo.VERDE, "Verde", Semaforo.AMARILLO, "Amarillo", Semaforo.ROJO, "Rojo", Semaforo.GRIS, "Gris"));

    private static final List<String> ENCABEZADOS_DEL_RESUMEN = List.of("Dato", "Cantidad", "Importe", "Detalle");
    private static final List<TipoDeColumna> TIPOS_DEL_RESUMEN =
            List.of(TipoDeColumna.TEXTO, TipoDeColumna.ENTERO, TipoDeColumna.IMPORTE, TipoDeColumna.TEXTO);

    private final CorteQueryService cortes;
    private final CatalogoQueryService catalogos;
    private final BankPackQueryService packs;
    private final EstadoDeCuentaQueryService estadoDeCuenta;
    private final IngestaQueryService ingesta;
    private final LibroDeCuadreRepository libro;
    private final EvaluadorExpresiones evaluador;
    private final AuditoriaService auditoria;
    private final Reloj reloj;

    public LibroDeCuadreService(
            CorteQueryService cortes,
            CatalogoQueryService catalogos,
            BankPackQueryService packs,
            EstadoDeCuentaQueryService estadoDeCuenta,
            IngestaQueryService ingesta,
            LibroDeCuadreRepository libro,
            EvaluadorExpresiones evaluador,
            AuditoriaService auditoria,
            Reloj reloj) {
        this.cortes = cortes;
        this.catalogos = catalogos;
        this.packs = packs;
        this.estadoDeCuenta = estadoDeCuenta;
        this.ingesta = ingesta;
        this.libro = libro;
        this.evaluador = evaluador;
        this.auditoria = auditoria;
        this.reloj = reloj;
    }

    /** El libro, listo para descargar. */
    public record Descarga(String nombre, byte[] contenido) {}

    /**
     * Un vale leído para el libro.
     *
     * @param formulas «Sí», o las fórmulas del pack que no cumple; vacío si no se pudo comprobar
     */
    record Vale(ValeDelLibro fila, String archivo, Map<String, String> raw, Optional<String> formulas) {

        Optional<Money> totalVale() {
            return calculado().map(SumasDeLiquidacion::totalVale);
        }

        Optional<Money> depositoEsperado() {
            return calculado().map(SumasDeLiquidacion::depositoEsperado);
        }

        /** Sus importes, si la corrida ya los calculó: sin corrida no hay comisión ni retenciones. */
        private Optional<SumasDeLiquidacion> calculado() {
            if (fila.valorPago() == null || fila.comision() == null || fila.iva() == null || fila.renta() == null) {
                return Optional.empty();
            }
            return Optional.of(new SumasDeLiquidacion(
                    1,
                    Money.exacto(fila.comision()),
                    Money.exacto(fila.valorPago()),
                    Money.exacto(fila.iva()),
                    Money.exacto(fila.renta())));
        }
    }

    /**
     * Las columnas del libro, sacadas de los layouts del pack: las originales en su orden, sin las de datos personales, y
     * el código de origen de cada campo canónico, para nombrar las calculadas (D-L5).
     */
    record Columnas(List<String> originales, Map<String, TipoDeColumna> tipos, Map<String, String> codigos) {

        static Columnas de(List<LayoutDelPack> layouts, List<Vale> vales) {
            List<String> originales = new ArrayList<>();
            Map<String, TipoDeColumna> tipos = new HashMap<>();
            Map<String, String> codigos = new HashMap<>();
            for (LayoutDelPack layout : layouts) {
                for (CampoDelLayout campo : layout.campos()) {
                    if (campo.datoPersonal() || campo.columna().isEmpty()) {
                        continue;
                    }
                    String columna = campo.columna().get();
                    if (!originales.contains(columna)) {
                        originales.add(columna);
                        tipos.put(columna, DECIMAL.equals(campo.tipo()) ? TipoDeColumna.IMPORTE : TipoDeColumna.TEXTO);
                    }
                    codigos.putIfAbsent(campo.destino(), columna);
                }
            }
            Set<String> sinLayout = new TreeSet<>();
            vales.forEach(vale -> sinLayout.addAll(vale.raw().keySet()));
            originales.forEach(sinLayout::remove);
            sinLayout.forEach(columna -> {
                originales.add(columna);
                tipos.put(columna, TipoDeColumna.TEXTO);
            });
            return new Columnas(List.copyOf(originales), Map.copyOf(tipos), Map.copyOf(codigos));
        }

        /** El código de origen del campo canónico, o el nombre del campo si ningún layout lo trae. */
        String codigo(String destino) {
            return codigos.getOrDefault(destino, destino);
        }

        /** El encabezado de una columna original: su código, con el nombre de la analista si se lo da (AP-398). */
        String encabezado(String original) {
            return NOMBRES_DE_LA_ANALISTA.entrySet().stream()
                    .filter(nombre -> original.equals(codigos.get(nombre.getKey())))
                    .map(nombre -> conCodigo(nombre.getKey()))
                    .findFirst()
                    .orElse(original);
        }

        /** «Ret Iva (EUUAVL)»: el nombre de la analista y el código de origen. */
        String conCodigo(String destino) {
            return NOMBRES_DE_LA_ANALISTA.get(destino) + " (" + codigo(destino) + ")";
        }

        String cincoDigitos() {
            return "Liquidación (" + codigo("numero_liquidacion") + "-2)";
        }
    }

    /**
     * Genera el libro del corte y registra la descarga en la auditoría.
     *
     * @return vacío si el corte no existe
     */
    @Transactional
    public Optional<Descarga> generar(long corteId, long usuarioId) {
        return cortes.porId(corteId).map(corte -> {
            String banco = catalogos.codigoDeBanco(corte.bancoId()).orElse("liquidador");
            PackDesplegado pack = packs.packDe(banco)
                    .orElseThrow(
                            () -> new IllegalStateException("El liquidador " + banco + " no tiene pack habilitado"));
            Vista vista = estadoDeCuenta.vista(corteId).orElseThrow();
            boolean conEstadoDeCuenta = ingesta.hayEstadoDeCuenta();
            List<ValeDelLibro> filas = libro.valesDelCorte(corteId);
            Map<Long, String> nombres = ingesta.nombres(
                    filas.stream().map(ValeDelLibro::archivoId).distinct().toList());
            Map<Long, Optional<LayoutDelPack>> layouts = new LinkedHashMap<>();
            nombres.forEach((archivo, nombre) -> layouts.put(archivo, layout(pack, nombre)));
            List<Vale> vales = vales(filas, nombres, layouts, pack);
            Columnas columnas = Columnas.de(
                    layouts.values().stream().flatMap(Optional::stream).toList(), vales);
            Optional<CatalogoDeCausales> causales = pack.pack().catalogoDeCausales();
            Map<Long, LocalDate> pagos = fechasDePago(vista);
            byte[] contenido = escribir(List.of(
                    resumen(corte, banco, pack, nombres, vales, vista, conEstadoDeCuenta),
                    base(
                            "Base normalizada",
                            columnas,
                            vales.stream()
                                    .filter(vale -> !vale.fila().esRechazo())
                                    .toList(),
                            pagos,
                            false,
                            causales),
                    base(
                            "Rechazados",
                            columnas,
                            vales.stream()
                                    .filter(vale -> vale.fila().esRechazo())
                                    .toList(),
                            pagos,
                            true,
                            causales),
                    tablaDinamica(columnas, vista, conEstadoDeCuenta),
                    estadoDeCuenta(columnas, vista, estadoDeCuenta.movimientosDelLibro(vista)),
                    comoSeCalcula(columnas, pack.pack().formulasAVerificar())));
            auditoria.registrar(usuarioId, DESCARGADO, TABLA, corteId, Map.of("reporte", "cuadre"));
            return new Descarga(
                    "libro-de-cuadre-" + banco + "-" + corte.fechaDesde() + "-a-" + corte.fechaHasta() + ".xlsx",
                    contenido);
        });
    }

    private static Optional<LayoutDelPack> layout(PackDesplegado pack, String nombre) {
        try {
            return Optional.of(LecturaDeExcel.layoutDeLiquidacion(pack, nombre));
        } catch (LecturaNoValida e) {
            return Optional.empty();
        }
    }

    /** Cada vale con su registro original y la comprobación de las fórmulas del pack, la misma de la corrida. */
    private List<Vale> vales(
            List<ValeDelLibro> filas,
            Map<Long, String> nombres,
            Map<Long, Optional<LayoutDelPack>> layouts,
            PackDesplegado pack) {
        CamposCanonicos campos = packs.comun()
                .flatMap(comun -> comun.pack().camposCanonicos())
                .orElseThrow(() -> new IllegalStateException("El pack común no está habilitado"));
        VerificacionDeFormulas formulas =
                new VerificacionDeFormulas(evaluador, pack.pack().formulasAVerificar(), campos.tiposDeExpresion());
        List<Vale> vales = new ArrayList<>();
        for (ValeDelLibro fila : filas) {
            Map<String, String> raw = JSON.readValue(fila.raw(), TEXTOS);
            Optional<String> comprobacion = layouts.get(fila.archivoId())
                    .map(layout ->
                            formulas.incumplidas(Normalizer.camposDelRegistro(layout, campos, raw, destinos(layout))))
                    .map(incumplidas -> incumplidas.isEmpty() ? SI : "No: " + String.join(", ", incumplidas));
            vales.add(new Vale(fila, nombres.get(fila.archivoId()), raw, comprobacion));
        }
        return vales;
    }

    private static Set<String> destinos(LayoutDelPack layout) {
        return layout.campos().stream()
                .map(CampoDelLayout::destino)
                .filter(destino -> !IGNORAR.equals(destino))
                .collect(Collectors.toSet());
    }

    private Hoja resumen(
            CorteDeBanco corte,
            String banco,
            PackDesplegado pack,
            Map<Long, String> nombres,
            List<Vale> vales,
            Vista vista,
            boolean conEstadoDeCuenta) {
        List<Vale> validos =
                vales.stream().filter(vale -> !vale.fila().esRechazo()).toList();
        List<Vale> rechazados =
                vales.stream().filter(vale -> vale.fila().esRechazo()).toList();
        List<List<String>> filas = new ArrayList<>();
        filas.add(dato("Liquidador", null, null, banco));
        filas.add(dato("Corte", null, null, corte.fechaDesde() + " a " + corte.fechaHasta()));
        filas.add(dato("Generado el", null, null, enEcuador()));
        filas.add(dato(
                "Versión del pack del liquidador", null, null, pack.pack().ref().packVersion()));
        filas.add(dato(
                "Archivos del liquidador", nombres.size(), null, String.join("; ", new TreeSet<>(nombres.values()))));
        filas.add(dato(
                "Vales válidos",
                validos.size(),
                suma(validos),
                "Sin rechazados ni anulados: la hoja «Base normalizada»"));
        filas.add(dato("Vales rechazados", rechazados.size(), suma(rechazados), "La hoja «Rechazados»"));
        filas.add(dato(
                "Vales que no cumplen las fórmulas del pack",
                (int) vales.stream()
                        .filter(vale -> vale.formulas().filter(SI::equals).isEmpty()
                                && vale.formulas().isPresent())
                        .count(),
                null,
                "Columna «¿Cumple las fórmulas del pack?»"));
        filas.add(dato(
                "Registros excluidos por el pack",
                (int) ingesta.declarados(List.copyOf(nombres.keySet()))
                        .excluidas()
                        .conteo(),
                null,
                "Cabeceras, totales de bloque y otros registros que no son vales (DIN-10): no suman"));
        filas.add(dato("Liquidaciones", vista.liquidaciones().size(), null, "La hoja «Tabla dinámica»"));
        if (conEstadoDeCuenta) {
            filas.addAll(control(vista));
        } else {
            filas.add(dato(
                    "Estado de cuenta",
                    null,
                    null,
                    "Sin estado de cuenta cargado: la tabla dinámica va sin la parte del banco (D-L6)"));
        }
        return new Hoja("Resumen", ENCABEZADOS_DEL_RESUMEN, filas, TIPOS_DEL_RESUMEN);
    }

    /** El control de la analista, «suma de los créditos = suma del depósito esperado» (CA-041-01). */
    private static List<List<String>> control(Vista vista) {
        Totales totales = vista.resumen().totales();
        Money creditos = vista.creditosDelPeriodo().stream()
                .map(MovimientoBancario::valor)
                .reduce(Money.CERO, Money::mas);
        List<List<String>> filas = new ArrayList<>();
        filas.add(dato(
                "Créditos del liquidador en el periodo",
                vista.creditosDelPeriodo().size(),
                creditos,
                "Desde el inicio del corte hasta " + EstadoDeCuentaQueryService.DIAS_DE_PAGO
                        + " días después de su fin. La hoja «Estado de cuenta» lleva todos los movimientos del"
                        + " liquidador, crucen o no"));
        filas.add(dato(BANCO, null, totales.valorEsperado(), "Total de la tabla dinámica"));
        filas.add(dato(
                "Acreditado a las liquidaciones",
                null,
                totales.acreditado(),
                "Sin el crédito de una liquidación rechazada ni los descartados: una persona dijo que no eran su pago."
                        + " Tampoco los posibles de una liquidación con varias acreditaciones, hasta que se decida"));
        filas.add(dato("Diferencia", null, totales.diferencia(), "Acreditado menos BANCO"));
        filas.add(dato(
                "Control",
                null,
                null,
                totales.cuadra()
                        ? "Cuadra: lo acreditado es igual a BANCO"
                        : "No cuadra: revise las liquidaciones en amarillo y en rojo"));
        filas.add(dato(
                "Créditos sin liquidación",
                totales.creditosSinLiquidacion(),
                totales.montoSinLiquidacion(),
                "No corresponden a ninguna liquidación de este corte"));
        for (Semaforo color : Semaforo.values()) {
            filas.add(dato(
                    "Liquidaciones en " + COLORES.get(color).toLowerCase(),
                    vista.resumen().de(color),
                    null,
                    null));
        }
        return filas;
    }

    private static List<String> dato(String dato, Integer cantidad, Money importe, String detalle) {
        return Arrays.asList(
                dato,
                cantidad == null ? null : cantidad.toString(),
                importe == null ? null : importe.toString(),
                detalle);
    }

    private static Money suma(List<Vale> vales) {
        return vales.stream().map(Vale::totalVale).flatMap(Optional::stream).reduce(Money.CERO, Money::mas);
    }

    /**
     * La fecha de pago de cada liquidación que ya cruzó con el estado de cuenta: la de su crédito, al confirmarlo una
     * persona (DIN-13). La que declara el liquidador no se usa aquí: la analista quiere la del banco (AP-398).
     */
    private static Map<Long, LocalDate> fechasDePago(Vista vista) {
        Map<Long, LocalDate> fechas = new HashMap<>();
        vista.liquidaciones()
                .forEach(linea -> linea.fechaPagoReal().ifPresent(fecha -> fechas.put(linea.liquidacionId(), fecha)));
        return fechas;
    }

    /**
     * La base de la analista: una fila por vale, con sus columnas originales y las calculadas (pasos 2 y 3), con los
     * nombres y los colores con que las busca (AP-398).
     *
     * @param pagos la fecha de pago de cada liquidación, por su identificador
     * @param conCausal si lleva la causal de rechazo y su descripción del catálogo del pack (AP-280)
     */
    private static Hoja base(
            String nombre,
            Columnas columnas,
            List<Vale> vales,
            Map<Long, LocalDate> pagos,
            boolean conCausal,
            Optional<CatalogoDeCausales> causales) {
        List<String> encabezados = new ArrayList<>(List.of("Archivo", "Fila"));
        List<TipoDeColumna> tipos = new ArrayList<>(List.of(TipoDeColumna.TEXTO, TipoDeColumna.ENTERO));
        columnas.originales().forEach(columna -> encabezados.add(columnas.encabezado(columna)));
        columnas.originales().forEach(columna -> tipos.add(columnas.tipos().get(columna)));
        encabezados.addAll(List.of(
                MARCA,
                T_VALE,
                "¿Cumple las fórmulas del pack?",
                columnas.cincoDigitos(),
                BANCO,
                FECHA_DE_PAGO,
                "Estado en el motor"));
        tipos.addAll(List.of(
                TipoDeColumna.TEXTO,
                TipoDeColumna.IMPORTE,
                TipoDeColumna.TEXTO,
                TipoDeColumna.TEXTO,
                TipoDeColumna.IMPORTE,
                TipoDeColumna.TEXTO,
                TipoDeColumna.TEXTO));
        if (conCausal) {
            encabezados.addAll(List.of("Causal", "Descripción de la causal"));
            tipos.addAll(Collections.nCopies(2, TipoDeColumna.TEXTO));
        }
        List<List<String>> filas = new ArrayList<>();
        for (Vale vale : vales) {
            List<String> fila = new ArrayList<>(
                    Arrays.asList(vale.archivo(), String.valueOf(vale.fila().fila())));
            columnas.originales().forEach(columna -> fila.add(vale.raw().get(columna)));
            fila.add(vale.fila().marca());
            fila.add(vale.totalVale().map(Money::toString).orElse(null));
            fila.add(vale.formulas().orElse("Sin comprobar: el pack no tiene un layout para el archivo"));
            fila.add(vale.fila().numeroLiquidacion5d());
            fila.add(vale.depositoEsperado().map(Money::toString).orElse(null));
            fila.add(Optional.ofNullable(vale.fila().liquidacionId())
                    .map(pagos::get)
                    .map(LocalDate::toString)
                    .orElse(null));
            fila.add(ESTADOS_DEL_VALE.getOrDefault(
                    vale.fila().estado(), vale.fila().estado()));
            if (conCausal) {
                fila.add(vale.fila().causal());
                fila.add(ReporteBancoService.descripcionDeLaCausal(vale.fila().causal(), causales));
            }
            filas.add(fila);
        }
        return new Hoja(nombre, encabezados, filas, tipos, Presentacion.SIMPLE, colores(columnas, encabezados));
    }

    /** En verde claro, lo que la analista usa para cuadrar; en amarillo, la marca. */
    private static Map<String, ColorDeColumna> colores(Columnas columnas, List<String> encabezados) {
        Map<String, ColorDeColumna> colores = new HashMap<>();
        Stream.concat(
                        Stream.of(T_VALE, BANCO, FECHA_DE_PAGO),
                        NOMBRES_DE_LA_ANALISTA.keySet().stream().map(columnas::conCodigo))
                .filter(encabezados::contains)
                .forEach(encabezado -> colores.put(encabezado, ColorDeColumna.VERDE_CLARO));
        colores.put(MARCA, ColorDeColumna.AMARILLO);
        return colores;
    }

    /** La tabla dinámica por liquidación y su cruce con el banco (paso 5), con una fila de totales. */
    static Hoja tablaDinamica(Columnas columnas, Vista vista, boolean conEstadoDeCuenta) {
        List<String> encabezados = List.of(
                "Liquidación",
                columnas.cincoDigitos(),
                "Fecha de corte",
                "Vales",
                T_VALE,
                "Comisión (" + columnas.codigo("comision") + ")",
                columnas.conCodigo(VALOR_PAGO),
                columnas.conCodigo(IVA),
                columnas.conCodigo(RENTA),
                BANCO,
                "Fecha del crédito",
                "Concepto del crédito",
                "Documento del crédito",
                "Monto acreditado",
                "Diferencia (acreditado − BANCO)",
                "Resultado",
                "Semáforo",
                FECHA_DE_PAGO,
                "De dónde sale la fecha de pago");
        List<TipoDeColumna> tipos =
                new ArrayList<>(List.of(TipoDeColumna.TEXTO, TipoDeColumna.TEXTO, TipoDeColumna.TEXTO));
        tipos.add(TipoDeColumna.ENTERO);
        tipos.addAll(Collections.nCopies(6, TipoDeColumna.IMPORTE));
        tipos.addAll(Collections.nCopies(3, TipoDeColumna.TEXTO));
        tipos.addAll(Collections.nCopies(2, TipoDeColumna.IMPORTE));
        tipos.addAll(Collections.nCopies(4, TipoDeColumna.TEXTO));
        List<List<String>> filas = new ArrayList<>();
        for (LineaDeLiquidacion linea : vista.liquidaciones()) {
            filas.add(liquidacion(linea, conEstadoDeCuenta));
        }
        // Los mismos totales que la fila de totales de SCR-011 (AP-287)
        Totales totales = vista.resumen().totales();
        filas.add(totales(totales.sumas(), totales, conEstadoDeCuenta));
        return new Hoja("Tabla dinámica", encabezados, filas, tipos);
    }

    private static List<String> liquidacion(LineaDeLiquidacion linea, boolean conEstadoDeCuenta) {
        SumasDeLiquidacion sumas = linea.sumas();
        // El crédito que una persona rechazó no es su pago: no se muestra ni se suma (como en el reporte al
        // liquidador).
        // El pago en varios créditos va en una fila: la fecha del último, los conceptos y documentos de todos y la suma
        // (AP-296)
        List<MovimientoBancario> pago = conEstadoDeCuenta ? linea.pagadaCon() : List.of();
        Optional<FechaDePago> fechaDePago = linea.fechaDePago();
        return Arrays.asList(
                linea.numeroLiquidacion().orElse(null),
                linea.numeroLiquidacion5d().orElse(null),
                linea.fechaCorte().map(Object::toString).orElse(null),
                String.valueOf(sumas.vales()),
                sumas.totalVale().toString(),
                sumas.comision().toString(),
                sumas.valorPago().toString(),
                sumas.retencionIva().toString(),
                sumas.retencionRenta().toString(),
                linea.valorEsperado().toString(),
                pago.stream()
                        .map(MovimientoBancario::fecha)
                        .max(Comparator.naturalOrder())
                        .map(Object::toString)
                        .orElse(null),
                unidos(pago, MovimientoBancario::concepto),
                unidos(pago, MovimientoBancario::documento),
                pago.isEmpty() ? null : linea.acreditado().toString(),
                pago.isEmpty() ? null : linea.diferencia().map(Money::toString).orElse(null),
                conEstadoDeCuenta ? RESULTADOS.get(linea.resultado()) : null,
                conEstadoDeCuenta ? COLORES.get(linea.semaforo()) : null,
                fechaDePago.map(fecha -> fecha.fecha().toString()).orElse(null),
                fechaDePago
                        .map(fecha -> switch (fecha.origen()) {
                            case ESTADO_DE_CUENTA -> "Estado de cuenta";
                            case LIQUIDADOR -> "Archivo del liquidador";
                        })
                        .orElse(null));
    }

    /** Los textos de los créditos de un pago, separados por « + »; nulo si no hay ninguno. */
    private static String unidos(List<MovimientoBancario> pago, Function<MovimientoBancario, String> texto) {
        return pago.isEmpty()
                ? null
                : pago.stream().map(texto).map(String::valueOf).collect(Collectors.joining(" + "));
    }

    /**
     * La fila de totales. La diferencia es la del control, acreditado total menos esperado total: también cuenta las
     * liquidaciones sin acreditación, que no tienen diferencia en su fila.
     */
    private static List<String> totales(SumasDeLiquidacion total, Totales totales, boolean conEstadoDeCuenta) {
        return Arrays.asList(
                "Total",
                null,
                null,
                String.valueOf(total.vales()),
                total.totalVale().toString(),
                total.comision().toString(),
                total.valorPago().toString(),
                total.retencionIva().toString(),
                total.retencionRenta().toString(),
                totales.valorEsperado().toString(),
                null,
                null,
                null,
                conEstadoDeCuenta ? totales.acreditado().toString() : null,
                conEstadoDeCuenta ? totales.diferencia().toString() : null,
                conEstadoDeCuenta ? (totales.cuadra() ? "Cuadra" : "No cuadra") : null,
                null,
                null,
                null);
    }

    /**
     * El estado de cuenta como lo arma la analista (paso 5; AP-291): cada movimiento del liquidador, cruce o no. Al que
     * cruza con una liquidación de la tabla dinámica se le copian las sumas de esa liquidación, como su BUSCARV, y
     * Observaciones dice qué pasa con cada uno. Al pie, el total de los que cruzan: «suma de los créditos = suma de
     * BANCO». El crédito que una persona rechazó o descartó no cruza, porque no es el pago de esa liquidación. Si el
     * pago llegó en varios créditos (AP-296), todos cruzan: el primero lleva las sumas de la liquidación y la diferencia
     * del pago entero, y los demás dicen de qué pago son; al pie, la liquidación se suma una sola vez.
     */
    static Hoja estadoDeCuenta(Columnas columnas, Vista vista, MovimientosDelLibro movimientos) {
        Map<Long, LineaDeLiquidacion> porCredito = new HashMap<>();
        Map<Long, LineaDeLiquidacion> rechazadoPara = new HashMap<>();
        Map<String, List<LineaDeLiquidacion>> porCincoDigitos = new HashMap<>();
        for (LineaDeLiquidacion linea : vista.liquidaciones()) {
            linea.pagadaCon().forEach(credito -> porCredito.put(credito.id(), linea));
            if (linea.resultado() == Resultado.RECHAZADA) {
                linea.acreditacion().ifPresent(credito -> rechazadoPara.put(credito.id(), linea));
            }
            if (linea.creditosDescartados()) {
                linea.creditos().forEach(credito -> rechazadoPara.put(credito.id(), linea));
            }
            linea.numeroLiquidacion5d()
                    .ifPresent(cinco -> porCincoDigitos
                            .computeIfAbsent(cinco, clave -> new ArrayList<>())
                            .add(linea));
        }
        Set<Long> delPeriodo =
                vista.creditosDelPeriodo().stream().map(MovimientoBancario::id).collect(Collectors.toSet());
        List<List<String>> filas = new ArrayList<>();
        Money acreditado = Money.CERO;
        SumasDeLiquidacion sumas = SumasDeLiquidacion.SIN_VALES;
        int cruzan = 0;
        Map<Long, MovimientoBancario> primeroDelPago = new HashMap<>();
        for (MovimientoBancario movimiento : movimientos.movimientos()) {
            Optional<LineaDeLiquidacion> linea =
                    Optional.ofNullable(porCredito.get(movimiento.id())).filter(suya -> esCredito(movimiento));
            if (linea.isPresent()) {
                LineaDeLiquidacion suya = linea.get();
                MovimientoBancario primero = primeroDelPago.putIfAbsent(suya.liquidacionId(), movimiento);
                if (primero == null) {
                    // La liquidación se suma una vez: con su único crédito o con el primero de su pago
                    filas.add(filaDelBanco(
                            movimiento,
                            SI,
                            suya.numeroLiquidacion().orElse(null),
                            Optional.of(suya.sumas()),
                            Optional.of(suya.acreditado().menos(suya.sumas().depositoEsperado())),
                            observacionDelCruce(suya, movimientos.textos())));
                    sumas = sumas.mas(suya.sumas());
                } else {
                    filas.add(filaDelBanco(
                            movimiento,
                            SI,
                            suya.numeroLiquidacion().orElse(null),
                            Optional.empty(),
                            Optional.empty(),
                            "Parte del mismo pago: sus sumas y su diferencia van en el crédito del " + primero.fecha()
                                    + ", documento " + primero.documento()));
                }
                acreditado = acreditado.mas(movimiento.valor());
                cruzan++;
            } else {
                filas.add(filaDelBanco(
                        movimiento,
                        "No",
                        null,
                        Optional.empty(),
                        Optional.empty(),
                        observacionSinCruce(
                                movimiento,
                                Optional.ofNullable(rechazadoPara.get(movimiento.id()))
                                        .filter(suya -> esCredito(movimiento)),
                                porCincoDigitos,
                                movimientos,
                                delPeriodo)));
            }
        }
        Money diferencia = acreditado.menos(sumas.depositoEsperado());
        filas.add(Arrays.asList(
                "Total de los que cruzan",
                null,
                null,
                null,
                acreditado.toString(),
                null,
                null,
                null,
                sumas.depositoEsperado().toString(),
                sumas.comision().toString(),
                sumas.retencionIva().toString(),
                sumas.totalVale().toString(),
                diferencia.toString(),
                (diferencia.esCero() ? "Cuadra" : "No cuadra") + ": " + cruzan + " movimientos cruzan"));
        List<TipoDeColumna> tipos = new ArrayList<>(Collections.nCopies(4, TipoDeColumna.TEXTO));
        tipos.add(TipoDeColumna.IMPORTE);
        tipos.addAll(Collections.nCopies(3, TipoDeColumna.TEXTO));
        tipos.addAll(Collections.nCopies(5, TipoDeColumna.IMPORTE));
        tipos.add(TipoDeColumna.TEXTO);
        return new Hoja(
                "Estado de cuenta",
                List.of(
                        "Fecha",
                        "Tipo",
                        "Concepto",
                        "Documento",
                        "Monto",
                        "Liquidación (5 dígitos)",
                        "¿Cruza?",
                        columnas.codigo("numero_liquidacion"),
                        "Suma de BANCO",
                        "Suma de " + columnas.codigo("comision"),
                        "Suma de " + columnas.codigo("iva"),
                        "Suma de T. VALE",
                        "Diferencia (Monto − Suma de BANCO)",
                        "Observaciones"),
                filas,
                tipos);
    }

    private static boolean esCredito(MovimientoBancario movimiento) {
        return CREDITO.equals(movimiento.tipo());
    }

    private static List<String> filaDelBanco(
            MovimientoBancario movimiento,
            String cruza,
            String liquidacion,
            Optional<SumasDeLiquidacion> sumas,
            Optional<Money> diferencia,
            String observacion) {
        return Arrays.asList(
                movimiento.fecha().toString(),
                esCredito(movimiento) ? "Crédito" : "Débito",
                movimiento.concepto(),
                movimiento.documento(),
                movimiento.valor().toString(),
                movimiento.liquidacion5d(),
                cruza,
                liquidacion,
                sumas.map(suma -> suma.depositoEsperado().toString()).orElse(null),
                sumas.map(suma -> suma.comision().toString()).orElse(null),
                sumas.map(suma -> suma.retencionIva().toString()).orElse(null),
                sumas.map(suma -> suma.totalVale().toString()).orElse(null),
                diferencia.map(Money::toString).orElse(null),
                observacion);
    }

    /** Qué pasa con el crédito de una liquidación del corte, con lo que escribió quien lo decidió. */
    static String observacionDelCruce(LineaDeLiquidacion linea, Map<Long, String> textos) {
        String observacion = observacionDelResultado(linea, textos);
        return linea.pagoEnVariosCreditos()
                ? observacion + ". Pago en " + linea.creditos().size() + " créditos que suman " + linea.acreditado()
                        + ": la diferencia es la del pago entero"
                : observacion;
    }

    private static String observacionDelResultado(LineaDeLiquidacion linea, Map<Long, String> textos) {
        Optional<String> texto = linea.cruceBancarioId().map(textos::get);
        return switch (linea.resultado()) {
            case POR_CRUZAR -> "Cuadra: falta lanzar el cruce con el estado de cuenta";
            case PROPUESTA ->
                linea.diferencia().filter(monto -> !monto.esCero()).isPresent()
                        ? "Diferencia: por decidir"
                        : "Cuadra: por confirmar";
            case CON_DIFERENCIA -> "Diferencia: por decidir";
            case CONFIRMADA -> "Confirmado";
            case CONFIRMADA_CON_DIFERENCIA ->
                texto.map(porQue -> "Confirmado con diferencia: " + porQue).orElse("Confirmado con diferencia");
            default -> RESULTADOS.get(linea.resultado());
        };
    }

    /**
     * Por qué un movimiento no cruza: es un débito, una persona dijo que no era el pago de la liquidación, ya cruzó en
     * otro corte, sus 5 dígitos no son de ninguna liquidación del corte, o lo son pero la liquidación tiene varios
     * créditos posibles, ya tiene el suyo o el crédito cae fuera de sus fechas de pago.
     */
    static String observacionSinCruce(
            MovimientoBancario movimiento,
            Optional<LineaDeLiquidacion> rechazada,
            Map<String, List<LineaDeLiquidacion>> porCincoDigitos,
            MovimientosDelLibro movimientos,
            Set<Long> delPeriodo) {
        if (!esCredito(movimiento)) {
            return "Débito: no se cruza";
        }
        if (rechazada.isPresent()) {
            LineaDeLiquidacion linea = rechazada.get();
            return (linea.creditosDescartados() ? "Descartado para la liquidación " : "Rechazado para la liquidación ")
                    + linea.numeroLiquidacion().orElse("sin número")
                    + linea.cruceBancarioId()
                            .map(movimientos.textos()::get)
                            .map(motivo -> ": " + motivo)
                            .orElse("");
        }
        if (movimientos.tomados().contains(movimiento.id())) {
            return "Cruzado con una liquidación de otro corte";
        }
        List<LineaDeLiquidacion> lineas = Optional.ofNullable(movimiento.liquidacion5d())
                .map(cinco -> porCincoDigitos.getOrDefault(cinco, List.of()))
                .orElse(List.of());
        if (lineas.isEmpty()) {
            return delPeriodo.contains(movimiento.id())
                    ? "Sin liquidación en este corte"
                    : "Sin liquidación en este corte, y fuera de sus fechas de pago";
        }
        if (lineas.size() > 1) {
            return "Un crédito con los 5 dígitos de varias liquidaciones";
        }
        LineaDeLiquidacion linea = lineas.getFirst();
        if (linea.resultado() == Resultado.COLISION) {
            return "Varios créditos para la misma liquidación";
        }
        return linea.acreditacion().isPresent() || !linea.pagadaCon().isEmpty()
                ? "Otro crédito para una liquidación que ya tiene el suyo"
                : "Con los 5 dígitos de una liquidación del corte, fuera de sus fechas de pago";
    }

    private static Hoja comoSeCalcula(Columnas columnas, List<Formula> formulas) {
        String delPack = formulas.isEmpty()
                ? "El pack no tiene fórmulas que comprobar"
                : formulas.stream()
                        .map(formula -> formula.id() + ": " + formula.expresion())
                        .collect(Collectors.joining("; "));
        List<List<String>> filas = List.of(
                List.of(
                        T_VALE,
                        columnas.codigo("comision") + " + " + columnas.codigo(VALOR_PAGO)
                                + ": la comisión más el total neto del vale",
                        "DIN-14",
                        "Los importes del vale que trae el archivo del liquidador"),
                List.of(
                        "¿Cumple las fórmulas del pack?",
                        delPack,
                        "DIN-14",
                        "La misma comprobación que hace la corrida con el registro original del vale"),
                List.of(
                        columnas.cincoDigitos(),
                        "Los 5 últimos dígitos del número de liquidación",
                        "DIN-11",
                        "Con ellos se busca el crédito en el estado de cuenta"),
                List.of(
                        BANCO,
                        columnas.codigo(VALOR_PAGO) + " − " + columnas.codigo(IVA) + " − " + columnas.codigo(RENTA)
                                + ": el total neto del vale menos la retención de IVA y la de renta",
                        "DIN-15",
                        "Lo que deposita el liquidador. En la tabla dinámica, sin los vales rechazados ni los anulados"),
                List.of(
                        FECHA_DE_PAGO,
                        "La fecha del crédito del estado de cuenta que pagó la liquidación del vale",
                        "DIN-13; AP-398",
                        "En las hojas de vales, vacía hasta que se confirma el cruce con el banco. La tabla dinámica"
                                + " muestra mientras tanto la del archivo del liquidador y dice de dónde sale"),
                List.of(
                        MARCA,
                        "La del archivo del liquidador en que vino el vale",
                        "DIN-08",
                        "No interviene en ningún cruce"),
                List.of(
                        "Tabla dinámica",
                        "Sumas por número completo de liquidación, sin rechazados ni anulados",
                        "DIN-12; AP-286",
                        "Las mismas cifras que el estado de cuenta del corte en el panel"),
                List.of(
                        "5 dígitos del concepto",
                        "Los dígitos de liquidación que el layout del estado de cuenta saca del concepto",
                        "DIN-11",
                        "El crédito cruza con la liquidación que tiene los mismos 5 dígitos y nadie más"),
                List.of(
                        "¿Cruza? y las sumas de la hoja «Estado de cuenta»",
                        "Sí, si el crédito es el de una liquidación de la tabla dinámica por sus 5 dígitos y nadie lo"
                                + " rechazó. Se le copian las sumas de esa liquidación, como el BUSCARV de la analista",
                        "DIN-11; AP-291; AP-296",
                        "Observaciones dice por qué no cruza cada uno de los demás. Si una persona eligió varios"
                                + " créditos como el pago, todos cruzan y las sumas van en el primero"),
                List.of(
                        "Total de los que cruzan",
                        "Suma del monto de los movimientos que cruzan y de las sumas de cada liquidación, una vez;"
                                + " cuadra si la diferencia es cero",
                        "AP-291; AP-296",
                        "Es el control de la analista. El de la hoja «Resumen» cuenta además las liquidaciones sin"
                                + " crédito"),
                List.of(
                        "Diferencia",
                        "Monto acreditado menos BANCO, al centavo",
                        "AP-277",
                        "Toda diferencia la decide una persona"),
                List.of(
                        "Total de la diferencia y control",
                        "Acreditado total menos BANCO total; cuadra si es cero",
                        "CA-041-01",
                        "Cuenta también las liquidaciones sin acreditación. Un total que cuadra puede esconder"
                                + " diferencias que se compensan: vea el semáforo de cada liquidación"),
                List.of(
                        "Importes",
                        "Números con dos decimales, sin fórmulas",
                        "AP-286 (D-L1, D-L2)",
                        "Los calcula el motor con decimales exactos; Excel solo los muestra"));
        return new Hoja("Cómo se calcula", List.of("Columna", "Cómo se calcula", "Regla", "Nota"), filas);
    }

    private String enEcuador() {
        return reloj.ahora()
                .atOffset(ZoneOffset.UTC)
                .atZoneSameInstant(Reloj.ZONA_NEGOCIO)
                .format(FECHA_Y_HORA);
    }

    private static byte[] escribir(List<Hoja> hojas) {
        try (ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            LibroDeSalida.escribir(hojas, salida);
            return salida.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
