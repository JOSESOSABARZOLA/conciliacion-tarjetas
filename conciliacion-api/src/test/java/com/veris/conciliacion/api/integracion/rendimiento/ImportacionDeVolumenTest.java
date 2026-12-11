package com.veris.conciliacion.api.integracion.rendimiento;

import static org.assertj.core.api.Assertions.assertThat;

import com.veris.conciliacion.api.integracion.BaseDeDatosDePrueba;
import com.veris.conciliacion.api.integracion.ConfiguracionDePrueba;
import com.veris.conciliacion.api.integracion.corrida.EscenarioDeConciliacion;
import com.veris.conciliacion.api.integracion.ingesta.ArchivosSinteticos;
import com.veris.conciliacion.api.sinteticos.GeneradorDeVolumen;
import com.veris.conciliacion.api.sinteticos.GeneradorDeVolumen.Archivos;
import com.veris.conciliacion.api.sinteticos.GeneradorDeVolumen.Escenario;
import com.veris.conciliacion.api.sinteticos.GeneradorDeVolumen.Pedido;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaService;
import com.veris.conciliacion.batch.aplicacion.ingesta.EntradaArchivo;
import com.veris.conciliacion.batch.aplicacion.ingesta.EstadoArchivo;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaService;
import com.veris.conciliacion.batch.aplicacion.ingesta.LecturaDeExcel;
import com.veris.conciliacion.batch.aplicacion.ingesta.OrigenArchivo;
import com.veris.conciliacion.batch.aplicacion.ingesta.ResultadoRecepcion;
import com.veris.conciliacion.batch.aplicacion.ingesta.TipoInsumo;
import com.veris.conciliacion.batch.aplicacion.parametros.BankPackQueryService;
import com.veris.conciliacion.batch.aplicacion.parametros.PackDesplegado;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import com.veris.conciliacion.core.pack.LayoutDelPack;
import com.veris.conciliacion.core.pack.RolLayout;
import com.veris.conciliacion.core.parsing.LectorXls;
import com.veris.conciliacion.core.parsing.LectorXlsx;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryPoolMXBean;
import java.lang.management.MemoryType;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.function.ToLongFunction;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Campaña 1 del PROMPT 22.2 (AP-339): la importación de Excel con volumen, VOL-01 a VOL-05, según
 * {@code 12-PLAN-PRUEBAS-VOLUMEN.md} §6.1 y {@code 13-RENDIMIENTO-IMPORTACION-EXCEL.md} §2. Cada escenario se mide por
 * etapas, con un calentamiento que no cuenta y 3 ejecuciones, cada una con archivos y un corte nuevos, y deja sus
 * cifras en {@code target/campana-1/}.
 *
 * <p>No corre con {@code mvn verify}: se pide con {@code -Drendimiento=true} y un escenario por ejecución de Maven
 * ({@code -Dtest=ImportacionDeVolumenTest#vol01ReporteValido}), para que cada uno use un contenedor nuevo. Datos
 * sintéticos. Los límites de entrada y el bloque son los de {@code .env.example} y no se cambian: VOL-04 (b), con el
 * límite de filas subido, no está autorizada.
 *
 * <p>Propiedades para una verificación pequeña: {@code campana.tamanos} (filas, separadas por comas),
 * {@code campana.repeticiones}, {@code campana.calentamiento} y {@code campana.con-limite=false}, que omite lo que
 * exige 65.536 filas o más.
 */
@Tag("rendimiento")
@EnabledIfSystemProperty(named = "rendimiento", matches = "true")
@SpringBootTest(
        properties = {
            ConfiguracionDePrueba.ALMACEN,
            ConfiguracionDePrueba.PACKS_RUTA,
            ConfiguracionDePrueba.PACKS_COMMIT,
            "conciliacion.entrada.tamano=20971520",
            ConfiguracionDePrueba.ENTRADA_FILAS,
            ConfiguracionDePrueba.ENTRADA_MIEMBROS,
            "conciliacion.entrada.zip.descomprimido=67108864",
            ConfiguracionDePrueba.ENTRADA_RELACION,
            "conciliacion.corrida.bloque=1000"
        })
@DisplayName("Campaña 1: importación de Excel con volumen (PROMPT 22.2; VOL-01 a VOL-05)")
class ImportacionDeVolumenTest {

    private static final Logger LOG = LoggerFactory.getLogger(ImportacionDeVolumenTest.class);

    /** Los de {@code .env.example}: filas por hoja con la cabecera, bytes por archivo y límites del ZIP. */
    private static final int LIMITE_DE_FILAS = 65_536;

    private static final long TAMANO_MAXIMO = 20_971_520L;
    private static final long DESCOMPRIMIDO_MAXIMO = 67_108_864L;
    private static final int RELACION_MAXIMA = 100;

    private static final int REPETICIONES = Integer.getInteger("campana.repeticiones", 3);
    private static final int CALENTAMIENTO = Integer.getInteger("campana.calentamiento", 10_000);
    private static final boolean CON_LIMITE = Boolean.parseBoolean(System.getProperty("campana.con-limite", "true"));

    /** Condiciones de parada comunes (12-PLAN-PRUEBAS-VOLUMEN §7). */
    private static final long DISCO_MINIMO = 50L << 30;

    private static final long MEMORIA_MAXIMA_PORCENTAJE = 90;
    private static final Duration ESPERA = Duration.ofMinutes(20);
    private static final Path SALIDA = Path.of("target", "campana-1");
    private static final String FORMATO_XLSX = "xlsx";
    private static final ZoneId ZONA_NEGOCIO = ZoneId.of("America/Guayaquil");
    private static final AtomicInteger EJECUCIONES = new AtomicInteger();

    @DynamicPropertySource
    static void baseDeDatos(DynamicPropertyRegistry registro) {
        BaseDeDatosDePrueba.registrar(registro);
    }

    @Autowired
    private IngestaService ingesta;

    @Autowired
    private CorridaService corridas;

    @Autowired
    private UsuarioQueryService usuarios;

    @Autowired
    private BankPackQueryService packs;

    @Autowired
    private JdbcTemplate jdbc;

    /** Lo que tardó una etapa, el pico de heap de la JVM mientras tanto y el tiempo del recolector. */
    private record Medida(long milisegundos, long picoMb, long recolectorMs) {}

    private record Medido<T>(T valor, Medida medida) {}

    /** Una ejecución: sus etapas en orden, y lo que se anota aparte (conteos, motivo, tamaños). */
    private record Ejecucion(Map<String, Medida> etapas, Map<String, String> datos) {

        long ms(String etapa) {
            return etapas.get(etapa).milisegundos();
        }

        long total(List<String> suma) {
            return suma.stream().mapToLong(this::ms).sum();
        }

        long pico() {
            return etapas.values().stream().mapToLong(Medida::picoMb).max().orElse(0);
        }
    }

    @BeforeEach
    void comprobarQueEsLaBaseDelContenedor() {
        String esperada = BaseDeDatosDePrueba.propiedades().get("spring.datasource.url");
        String usada = jdbc.execute(
                (ConnectionCallback<String>) conexion -> conexion.getMetaData().getURL());
        assertThat(usada)
                .as("Parada: la prueba no apunta al contenedor de la campaña")
                .startsWith(esperada.split("\\?")[0]);
    }

    @Test
    @DisplayName("VOL-01 Reporte válido por tamaño: recepción, lectura, validación e inserción")
    void vol01ReporteValido() throws IOException {
        Informe informe = new Informe("VOL-01");
        cargarReporte(Escenario.VALIDO, CALENTAMIENTO);
        List<String> total = List.of("Recepción", "Validación", "Inserción");
        informe.cabecera(
                "Filas",
                "Tamaño del `.xlsx`",
                "Recepción",
                "Lectura",
                "Validación",
                "Inserción",
                "Total",
                "Filas/s",
                "Pico de heap");
        for (int filas : tamanos(
                CON_LIMITE
                        ? new int[] {10_000, 25_000, 50_000, LIMITE_DE_FILAS - 1}
                        : new int[] {10_000, 25_000, 50_000})) {
            Escenario escenario = filas == LIMITE_DE_FILAS - 1 ? Escenario.EN_EL_LIMITE : Escenario.VALIDO;
            List<Ejecucion> ejecuciones = new ArrayList<>();
            for (int n = 0; n < REPETICIONES; n++) {
                ejecuciones.add(informe.anotar(filas, cargarReporte(escenario, filas)));
            }
            informe.fila(
                    miles(filas),
                    mediana(ejecuciones, e -> Long.parseLong(e.datos().get("kb"))) + " KB",
                    segundos(ejecuciones, "Recepción"),
                    segundos(ejecuciones, "Lectura"),
                    segundos(ejecuciones, "Validación"),
                    segundos(ejecuciones, "Inserción"),
                    segundos(ejecuciones, e -> e.total(total)),
                    porSegundo(filas, ejecuciones, total),
                    heap(ejecuciones));
        }
        informe.escribir();
    }

    @Test
    @DisplayName("VOL-02 Entrega válida por tamaño: recepción, lectura de los 3 .xls y validación")
    void vol02EntregaValida() throws IOException {
        Informe informe = new Informe("VOL-02");
        recibirEntrega(Escenario.VALIDO, CALENTAMIENTO);
        List<String> total = List.of("Recepción", "Validación");
        informe.cabecera(
                "Vales",
                "Tamaño del ZIP",
                "Recepción",
                "Lectura de los 3 `.xls`",
                "Validación",
                "Total",
                "Vales/s",
                "Pico de heap");
        for (int filas : tamanos(
                CON_LIMITE
                        ? new int[] {10_000, 25_000, 50_000, LIMITE_DE_FILAS - 1}
                        : new int[] {10_000, 25_000, 50_000})) {
            Escenario escenario = filas == LIMITE_DE_FILAS - 1 ? Escenario.EN_EL_LIMITE : Escenario.VALIDO;
            List<Ejecucion> ejecuciones = new ArrayList<>();
            int vales = 0;
            for (int n = 0; n < REPETICIONES; n++) {
                Ejecucion ejecucion = recibirEntrega(escenario, filas);
                vales = Integer.parseInt(ejecucion.datos().get("vales"));
                ejecuciones.add(informe.anotar(vales, ejecucion));
            }
            informe.fila(
                    miles(vales),
                    mediana(ejecuciones, e -> Long.parseLong(e.datos().get("kb"))) + " KB",
                    segundos(ejecuciones, "Recepción"),
                    segundos(ejecuciones, "Lectura"),
                    segundos(ejecuciones, "Validación"),
                    segundos(ejecuciones, e -> e.total(total)),
                    porSegundo(vales, ejecuciones, total),
                    heap(ejecuciones));
        }
        informe.escribir();
    }

    @Test
    @DisplayName("VOL-03 Rechazos con volumen: cuánto tarda, con qué memoria y sin dejar nada cargado a medias")
    void vol03Rechazos() throws IOException {
        Informe informe = new Informe("VOL-03");
        cargarReporte(Escenario.VALIDO, CALENTAMIENTO);
        informe.cabecera(
                "Escenario",
                "Filas",
                "Tiempo hasta el rechazo",
                "Validación",
                "Pico de heap",
                "Motivo registrado",
                "¿Quedó algo cargado?");
        int filas = tamanos(new int[] {50_000})[0];
        List<Escenario> escenarios = CON_LIMITE
                ? List.of(Escenario.DESCUADRADO, Escenario.SIN_COLUMNA, Escenario.SOBRE_EL_LIMITE)
                : List.of(Escenario.DESCUADRADO, Escenario.SIN_COLUMNA);
        for (Escenario escenario : escenarios) {
            int filasDelEscenario = escenario == Escenario.SOBRE_EL_LIMITE ? LIMITE_DE_FILAS : filas;
            List<Ejecucion> ejecuciones = new ArrayList<>();
            for (int n = 0; n < REPETICIONES; n++) {
                ejecuciones.add(informe.anotar(filasDelEscenario, rechazar(escenario, filasDelEscenario)));
            }
            informe.fila(
                    "`" + escenario.name() + "`",
                    miles(filasDelEscenario),
                    segundos(ejecuciones, e -> e.total(List.of("Recepción", "Validación"))),
                    segundos(ejecuciones, "Validación"),
                    heap(ejecuciones),
                    ejecuciones.getFirst().datos().get("motivo"),
                    algoCargado(ejecuciones));
        }
        informe.escribir();
    }

    @Test
    @DisplayName("VOL-04 (a) Reporte de 100.000 filas con el límite actual: se rechaza por el límite")
    void vol04ReporteDeCienMilConElLimiteActual() throws IOException {
        Informe informe = new Informe("VOL-04");
        cargarReporte(Escenario.VALIDO, CALENTAMIENTO);
        informe.cabecera(
                "Variante",
                "Configuración",
                "Tiempo hasta el rechazo",
                "Validación",
                "Pico de heap",
                "Resultado",
                "¿Quedó algo cargado?");
        if (!CON_LIMITE) {
            informe.escribir();
            return;
        }
        int filas = 100_000;
        List<Ejecucion> ejecuciones = new ArrayList<>();
        for (int n = 0; n < REPETICIONES; n++) {
            ejecuciones.add(informe.anotar(filas, rechazar(Escenario.VALIDO, filas)));
        }
        informe.fila(
                "(a) Límite actual",
                miles(LIMITE_DE_FILAS) + " filas",
                segundos(ejecuciones, e -> e.total(List.of("Recepción", "Validación"))),
                segundos(ejecuciones, "Validación"),
                heap(ejecuciones),
                "Rechazado: " + ejecuciones.getFirst().datos().get("motivo"),
                algoCargado(ejecuciones));
        informe.escribir();
    }

    @Test
    @DisplayName("VOL-05 Partidas repetidas en el cruce, frente al válido del mismo tamaño")
    void vol05PartidasRepetidas() throws IOException {
        Informe informe = new Informe("VOL-05");
        EscenarioDeConciliacion escenarios = new EscenarioDeConciliacion(ingesta, corridas, usuarios, jdbc);
        conciliar(escenarios, Escenario.VALIDO, CALENTAMIENTO);
        informe.cabecera(
                "Filas",
                "Escenario",
                "Repetidas generadas",
                "Errores `COLISION`",
                "Corrida completa",
                "`CRUZAR`",
                "`CLASIFICAR`",
                "Vales, conciliados y errores");
        for (int filas : tamanos(new int[] {25_000, 50_000})) {
            Map<Escenario, Long> cruce = new LinkedHashMap<>();
            for (Escenario escenario : List.of(Escenario.VALIDO, Escenario.REPETIDAS)) {
                List<Ejecucion> ejecuciones = new ArrayList<>();
                for (int n = 0; n < REPETICIONES; n++) {
                    ejecuciones.add(informe.anotar(filas, conciliar(escenarios, escenario, filas)));
                }
                cruce.put(escenario, mediana(ejecuciones, e -> e.ms("CRUZAR")));
                Map<String, String> datos = ejecuciones.getFirst().datos();
                informe.fila(
                        miles(filas),
                        "`" + escenario.name() + "`",
                        miles(Long.parseLong(datos.get("repetidas"))),
                        rango(ejecuciones, e -> Long.parseLong(e.datos().get("colision"))),
                        segundos(ejecuciones, "Corrida completa"),
                        segundos(ejecuciones, "CRUZAR"),
                        segundos(ejecuciones, "CLASIFICAR"),
                        datos.get("conteos"));
            }
            informe.nota("Con %s filas, `CRUZAR` de `REPETIDAS` frente a `VALIDO`: %d %% (medianas)."
                    .formatted(
                            miles(filas),
                            cruce.get(Escenario.REPETIDAS) * 100 / Math.max(1, cruce.get(Escenario.VALIDO))));
        }
        informe.escribir();
    }

    /** Recibe, lee aparte, valida y carga un reporte; comprueba que se cargó entero. */
    private Ejecucion cargarReporte(Escenario escenario, int filas) {
        comprobarElEquipo();
        Archivos archivos = generar(escenario, filas);
        try {
            Map<String, Medida> etapas = new LinkedHashMap<>();
            Medido<Long> recibido =
                    medir("recepción", () -> recibir(archivos.reporteBc(), TipoInsumo.PARTIDAS_ABIERTAS_ERP));
            etapas.put("Recepción", recibido.medida());
            Medido<Integer> leidas = medir("lectura", () -> leerReporte(archivos.reporteBc()));
            etapas.put("Lectura", leidas.medida());
            Medido<EstadoArchivo> validado = medir("validación", () -> ingesta.validar(recibido.valor()));
            etapas.put("Validación", validado.medida());
            assertThat(validado.valor()).as(motivo(recibido.valor())).isEqualTo(EstadoArchivo.VALIDADO);
            Medido<EstadoArchivo> cargado = medir("inserción", () -> ingesta.cargarReporteErp(recibido.valor()));
            etapas.put("Inserción", cargado.medida());
            assertThat(cargado.valor()).isEqualTo(EstadoArchivo.PROCESADO);
            assertThat(leidas.valor()).isEqualTo(archivos.partidas());
            assertThat(partidasDe(recibido.valor())).isEqualTo(archivos.partidas());
            return new Ejecucion(etapas, Map.of("kb", Long.toString(tamano(archivos.reporteBc()) >> 10)));
        } finally {
            borrar(archivos);
        }
    }

    /** Recibe una entrega, lee aparte sus 3 Excel y la valida; comprueba que sus 3 Excel quedan validados. */
    private Ejecucion recibirEntrega(Escenario escenario, int filas) {
        comprobarElEquipo();
        Archivos archivos = generar(escenario, filas);
        try {
            Map<String, Medida> etapas = new LinkedHashMap<>();
            Medido<Long> recibido = medir("recepción", () -> recibir(archivos.entrega(), TipoInsumo.LIQUIDACION));
            etapas.put("Recepción", recibido.medida());
            Medido<Integer> leidas = medir("lectura", () -> leerEntrega(archivos.entrega()));
            etapas.put("Lectura", leidas.medida());
            Medido<EstadoArchivo> validado = medir("validación", () -> ingesta.validar(recibido.valor()));
            etapas.put("Validación", validado.medida());
            assertThat(validado.valor()).as(motivo(recibido.valor())).isEqualTo(EstadoArchivo.VALIDADO);
            assertThat(hijos(recibido.valor(), "VALIDADO")).isEqualTo(3);
            assertThat(leidas.valor()).isGreaterThanOrEqualTo(archivos.vales());
            return new Ejecucion(
                    etapas,
                    Map.of(
                            "kb", Long.toString(tamano(archivos.entrega()) >> 10),
                            "vales", Integer.toString(archivos.vales()),
                            "filas leídas", Integer.toString(leidas.valor())));
        } finally {
            borrar(archivos);
        }
    }

    /**
     * Recibe y valida lo que se espera rechazado: la entrega si es {@code DESCUADRADO}, el reporte si no. Comprueba que
     * queda rechazado con su motivo y que no deja nada cargado.
     */
    private Ejecucion rechazar(Escenario escenario, int filas) {
        comprobarElEquipo();
        Archivos archivos = generar(escenario, filas);
        try {
            boolean entrega = escenario == Escenario.DESCUADRADO;
            Map<String, Medida> etapas = new LinkedHashMap<>();
            Medido<Long> recibido = medir(
                    "recepción",
                    () -> entrega
                            ? recibir(archivos.entrega(), TipoInsumo.LIQUIDACION)
                            : recibir(archivos.reporteBc(), TipoInsumo.PARTIDAS_ABIERTAS_ERP));
            etapas.put("Recepción", recibido.medida());
            Medido<EstadoArchivo> validado = medir("validación", () -> ingesta.validar(recibido.valor()));
            etapas.put("Validación", validado.medida());
            assertThat(validado.valor()).isEqualTo(EstadoArchivo.RECHAZADO);
            String motivo;
            long cargado;
            if (entrega) {
                assertThat(hijos(recibido.valor(), "RECHAZADO")).isEqualTo(3);
                motivo = jdbc.queryForObject(
                        "SELECT min(error_detalle) FROM archivos_ingestados WHERE archivo_padre_id = ?",
                        String.class,
                        recibido.valor());
                cargado = jdbc.queryForObject(
                        "SELECT count(*) FROM transacciones_canonicas t JOIN archivos_ingestados a"
                                + " ON a.id = t.archivo_id WHERE a.archivo_padre_id = ?",
                        Long.class,
                        recibido.valor());
            } else {
                motivo = errorDe(recibido.valor());
                cargado = partidasDe(recibido.valor());
            }
            assertThat(motivo).as("Parada: un rechazo sin su motivo").isNotBlank();
            assertThat(cargado).as("Parada: un rechazo que deja filas cargadas").isZero();
            return new Ejecucion(etapas, Map.of("motivo", motivo, "cargado", Long.toString(cargado)));
        } finally {
            borrar(archivos);
        }
    }

    /** Recibe la entrega, carga el reporte y concilia el corte; la ecuación de control tiene que cuadrar. */
    private Ejecucion conciliar(EscenarioDeConciliacion escenarios, Escenario escenario, int filas) {
        comprobarElEquipo();
        Archivos archivos = generar(escenario, filas);
        try {
            long zip = escenarios.recibirEntrega(Files.readAllBytes(archivos.entrega()));
            escenarios.cargarReporte("reporte-de-volumen.xlsx", Files.readAllBytes(archivos.reporteBc()));
            long corte = escenarios.corteDe(zip);
            Map<String, Medida> etapas = new LinkedHashMap<>();
            Medido<Long> corrida = medir("corrida", () -> escenarios.conciliar(corte, ESPERA));
            etapas.put("Corrida completa", corrida.medida());
            assertThat(escenarios.estado(corrida.valor())).isEqualTo("COMPLETADA");
            Map<String, Object> resultados = jdbc.queryForMap(
                    "SELECT (resultados->>'cuadra_conteo')::boolean AND (resultados->>'cuadra_monto')::boolean"
                            + " AS cuadra, (resultados->'conteos'->>'total')::int AS total,"
                            + " (resultados->'conteos'->>'conciliadas')::int AS conciliadas,"
                            + " (resultados->'conteos'->>'errores_abiertos')::int AS errores"
                            + " FROM corridas WHERE id = ?",
                    corrida.valor());
            assertThat(resultados)
                    .as("Parada: la ecuación de control no cuadra")
                    .containsEntry("cuadra", true);
            pasos(corrida.valor()).forEach((paso, ms) -> etapas.put(paso, new Medida(ms, 0, 0)));
            long colision = jdbc.queryForObject(
                    "SELECT count(*) FROM errores_conciliacion WHERE corte_id = ? AND motivo = 'COLISION'",
                    Long.class,
                    corte);
            return new Ejecucion(
                    etapas,
                    Map.of(
                            "repetidas", Integer.toString(archivos.repetidas()),
                            "colision", Long.toString(colision),
                            "conteos",
                                    "%s, %s y %s"
                                            .formatted(
                                                    miles(((Number) resultados.get("total")).longValue()),
                                                    miles(((Number) resultados.get("conciliadas")).longValue()),
                                                    miles(((Number) resultados.get("errores")).longValue()))));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            borrar(archivos);
        }
    }

    /** Cuánto tardó cada paso del job de la conciliación, según Spring Batch, en milisegundos. */
    private Map<String, Long> pasos(long corrida) {
        Map<String, Long> pasos = new LinkedHashMap<>();
        for (Map<String, Object> paso : jdbc.queryForList(
                "SELECT s.step_name AS paso,"
                        + " round(extract(epoch FROM (s.end_time - s.start_time)) * 1000) AS ms"
                        + " FROM batch_step_execution s"
                        + " JOIN batch_job_execution j ON j.job_execution_id = s.job_execution_id"
                        + " JOIN corridas c ON c.job_instance_id = j.job_instance_id"
                        + " WHERE c.id = ? ORDER BY s.step_execution_id",
                corrida)) {
            pasos.put((String) paso.get("paso"), ((Number) paso.get("ms")).longValue());
        }
        return pasos;
    }

    private Archivos generar(Escenario escenario, int filas) {
        Archivos archivos = GeneradorDeVolumen.generar(
                Path.of(ConfiguracionDePrueba.RUTA_PACKS),
                SALIDA.resolve("ejecucion-" + EJECUCIONES.incrementAndGet()),
                new Pedido(
                        escenario,
                        filas,
                        ArchivosSinteticos.nuevoCorte(),
                        ArchivosSinteticos.nuevaSemilla(),
                        LIMITE_DE_FILAS,
                        TAMANO_MAXIMO));
        LOG.info(
                "MEDICION generado {} con {} filas: {} vales, {} partidas",
                escenario,
                filas,
                archivos.vales(),
                archivos.partidas());
        return archivos;
    }

    /** Los Excel y el ZIP generados se borran al terminar cada ejecución; el manifiesto se queda. */
    private static void borrar(Archivos archivos) {
        try {
            Files.deleteIfExists(archivos.entrega());
            Files.deleteIfExists(archivos.reporteBc());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private long recibir(Path archivo, TipoInsumo tipo) {
        try (InputStream contenido = Files.newInputStream(archivo)) {
            ResultadoRecepcion resultado = ingesta.recibir(new EntradaArchivo(
                    archivo.getFileName().toString(),
                    OrigenArchivo.CARGA_MANUAL,
                    tipo,
                    tipo.usaPackComun() ? null : EscenarioDeConciliacion.DINERS,
                    usuarios.idDelSistema(),
                    contenido));
            assertThat(resultado).isInstanceOf(ResultadoRecepcion.Recibido.class);
            return ((ResultadoRecepcion.Recibido) resultado).archivoId();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** La lectura aislada del reporte (PRU-05): el lector .xlsx con el layout del pack común, sin base de datos. */
    private int leerReporte(Path reporte) {
        LayoutDelPack layout = packs.comun().orElseThrow().pack().layouts().stream()
                .filter(candidato -> candidato.rol() == RolLayout.PARTIDAS_ABIERTAS)
                .filter(candidato -> candidato
                        .archivo()
                        .formatoDeLectura()
                        .filter(FORMATO_XLSX::equals)
                        .isPresent())
                .findFirst()
                .orElseThrow();
        try (InputStream contenido = Files.newInputStream(reporte)) {
            return LectorXlsx.leer(
                            contenido,
                            layout.archivo(),
                            LIMITE_DE_FILAS,
                            new LectorXlsx.Limites(DESCOMPRIMIDO_MAXIMO, RELACION_MAXIMA))
                    .filas()
                    .size();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** La lectura aislada de la entrega (PRU-05): cada .xls del ZIP con el lector .xls y su layout de Diners. */
    private int leerEntrega(Path entrega) {
        PackDesplegado diners = packs.packDe(EscenarioDeConciliacion.DINERS).orElseThrow();
        int filas = 0;
        try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(entrega))) {
            for (ZipEntry miembro = zip.getNextEntry(); miembro != null; miembro = zip.getNextEntry()) {
                if (miembro.isDirectory()) {
                    continue;
                }
                String nombre = Path.of(miembro.getName()).getFileName().toString();
                byte[] excel = zip.readAllBytes();
                filas += LectorXls.leer(
                                new ByteArrayInputStream(excel),
                                LecturaDeExcel.layoutDeLiquidacion(diners, nombre)
                                        .archivo(),
                                LIMITE_DE_FILAS)
                        .filas()
                        .size();
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return filas;
    }

    private int hijos(long zip, String estado) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM archivos_ingestados WHERE archivo_padre_id = ? AND estado = ?",
                Integer.class,
                zip,
                estado);
    }

    private long partidasDe(long reporte) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM partidas_abiertas_erp WHERE archivo_id = ?", Long.class, reporte);
    }

    private String errorDe(long archivo) {
        return jdbc.queryForObject(
                "SELECT coalesce(error_detalle, '') FROM archivos_ingestados WHERE id = ?", String.class, archivo);
    }

    private String motivo(long archivo) {
        return "motivo del rechazo: " + errorDe(archivo);
    }

    private static long tamano(Path archivo) {
        try {
            return Files.size(archivo);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Ejecuta la acción y anota cuánto tardó, el pico de heap y el tiempo del recolector mientras tanto. */
    private static <T> Medido<T> medir(String que, Supplier<T> accion) {
        List<MemoryPoolMXBean> zonas = ManagementFactory.getMemoryPoolMXBeans().stream()
                .filter(zona -> zona.getType() == MemoryType.HEAP)
                .toList();
        List<GarbageCollectorMXBean> recolectores = ManagementFactory.getGarbageCollectorMXBeans();
        System.gc();
        zonas.forEach(MemoryPoolMXBean::resetPeakUsage);
        long recolectorAntes = tiempoDelRecolector(recolectores);
        Instant inicio = Instant.now();
        T valor = accion.get();
        long milisegundos = Duration.between(inicio, Instant.now()).toMillis();
        long pico =
                zonas.stream().mapToLong(zona -> zona.getPeakUsage().getUsed()).sum() >> 20;
        Medida medida = new Medida(milisegundos, pico, tiempoDelRecolector(recolectores) - recolectorAntes);
        LOG.info("MEDICION {}: {} ms, pico de {} MB, recolector {} ms", que, milisegundos, pico, medida.recolectorMs());
        return new Medido<>(valor, medida);
    }

    private static long tiempoDelRecolector(List<GarbageCollectorMXBean> recolectores) {
        return recolectores.stream()
                .mapToLong(GarbageCollectorMXBean::getCollectionTime)
                .filter(ms -> ms > 0)
                .sum();
    }

    /** Las condiciones de parada del equipo: 50 GB de disco libre y no más del 90 % de su memoria en uso. */
    private static void comprobarElEquipo() {
        try {
            Files.createDirectories(SALIDA);
            assertThat(Files.getFileStore(SALIDA).getUsableSpace())
                    .as("Parada: menos de 50 GB de disco libre")
                    .isGreaterThanOrEqualTo(DISCO_MINIMO);
            assertThat(memoriaEnUsoDelEquipo())
                    .as("Parada: más del 90 % de la memoria del equipo en uso")
                    .isLessThanOrEqualTo(MEMORIA_MAXIMA_PORCENTAJE);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** El porcentaje de memoria del equipo en uso, según Linux; fuera de Linux no se comprueba. */
    private static long memoriaEnUsoDelEquipo() throws IOException {
        Path memoria = Path.of("/proc/meminfo");
        if (!Files.isReadable(memoria)) {
            return 0;
        }
        Map<String, Long> kb = new LinkedHashMap<>();
        for (String linea : Files.readAllLines(memoria, StandardCharsets.UTF_8)) {
            String[] partes = linea.split(":\\s+");
            if (partes.length == 2) {
                kb.put(partes[0], Long.parseLong(partes[1].replace(" kB", "").trim()));
            }
        }
        return 100 - kb.getOrDefault("MemAvailable", 0L) * 100 / kb.getOrDefault("MemTotal", 1L);
    }

    private static int[] tamanos(int[] porOmision) {
        String pedidos = System.getProperty("campana.tamanos");
        if (pedidos == null || pedidos.isBlank()) {
            return porOmision;
        }
        return Arrays.stream(pedidos.split(","))
                .map(String::trim)
                .mapToInt(Integer::parseInt)
                .toArray();
    }

    private static long mediana(List<Ejecucion> ejecuciones, ToLongFunction<Ejecucion> valor) {
        long[] valores = ejecuciones.stream().mapToLong(valor).sorted().toArray();
        return valores[valores.length / 2];
    }

    private static String rango(List<Ejecucion> ejecuciones, ToLongFunction<Ejecucion> valor) {
        long minimo = ejecuciones.stream().mapToLong(valor).min().orElse(0);
        long maximo = ejecuciones.stream().mapToLong(valor).max().orElse(0);
        return minimo == maximo ? miles(minimo) : miles(minimo) + " a " + miles(maximo);
    }

    private static String segundos(List<Ejecucion> ejecuciones, String etapa) {
        return segundos(ejecuciones, e -> e.ms(etapa));
    }

    /** La mediana en segundos y, entre paréntesis, el rango de las ejecuciones. */
    private static String segundos(List<Ejecucion> ejecuciones, ToLongFunction<Ejecucion> ms) {
        long minimo = ejecuciones.stream().mapToLong(ms).min().orElse(0);
        long maximo = ejecuciones.stream().mapToLong(ms).max().orElse(0);
        return "%s s (%s a %s)".formatted(centesimas(mediana(ejecuciones, ms)), centesimas(minimo), centesimas(maximo));
    }

    private static String porSegundo(int filas, List<Ejecucion> ejecuciones, List<String> total) {
        long ms = mediana(ejecuciones, e -> e.total(total));
        return miles(ms == 0 ? 0 : filas * 1000L / ms);
    }

    private static String heap(List<Ejecucion> ejecuciones) {
        return "%d MB (%s MB)".formatted(mediana(ejecuciones, Ejecucion::pico), rango(ejecuciones, Ejecucion::pico));
    }

    private static String algoCargado(List<Ejecucion> ejecuciones) {
        return ejecuciones.stream().allMatch(e -> e.datos().get("cargado").equals("0")) ? "No" : "Sí";
    }

    private static String centesimas(long ms) {
        return "%d,%02d".formatted(ms / 1000, ms % 1000 / 10);
    }

    private static String miles(long valor) {
        return String.format(Locale.ROOT, "%,d", valor).replace(',', '.');
    }

    /** Las cifras de un escenario: la tabla de medianas del documento 13 y, debajo, cada ejecución. */
    private static final class Informe {

        private final String escenario;
        private final List<String> tabla = new ArrayList<>();
        private final List<String> notas = new ArrayList<>();
        private final List<String> ejecuciones = new ArrayList<>();
        private final String inicio;

        Informe(String escenario) {
            this.escenario = escenario;
            this.inicio = LocalDateTime.now(ZONA_NEGOCIO).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
                    + "; carga del equipo " + cargaDelEquipo();
        }

        void cabecera(String... columnas) {
            tabla.add("| " + String.join(" | ", columnas) + " |");
            tabla.add("|" + "---|".repeat(columnas.length));
        }

        void fila(String... celdas) {
            tabla.add("| " + String.join(" | ", celdas) + " |");
        }

        void nota(String texto) {
            notas.add(texto);
        }

        Ejecucion anotar(long tamano, Ejecucion ejecucion) {
            StringBuilder linea = new StringBuilder("- ").append(miles(tamano)).append(":");
            ejecucion
                    .etapas()
                    .forEach((etapa, medida) -> linea.append(" %s %d ms, %d MB, recolector %d ms;"
                            .formatted(etapa, medida.milisegundos(), medida.picoMb(), medida.recolectorMs())));
            ejecucion.datos().forEach((clave, valor) -> linea.append(" %s: %s;".formatted(clave, valor)));
            ejecuciones.add(linea.toString());
            return ejecucion;
        }

        void escribir() throws IOException {
            List<String> lineas = new ArrayList<>();
            lineas.add("## " + escenario);
            lineas.add("");
            lineas.add("Inicio: " + inicio + ". Fin: "
                    + LocalDateTime.now(ZONA_NEGOCIO).format(DateTimeFormatter.ofPattern("HH:mm"))
                    + "; carga del equipo "
                    + cargaDelEquipo() + ". Heap máximo de la JVM: "
                    + (Runtime.getRuntime().maxMemory() >> 20)
                    + " MB. Repeticiones: " + REPETICIONES + "; calentamiento de " + miles(CALENTAMIENTO)
                    + " filas, que no cuenta.");
            lineas.add("");
            lineas.addAll(tabla);
            lineas.add("");
            notas.forEach(nota -> lineas.addAll(List.of(nota, "")));
            lineas.add("### Cada ejecución");
            lineas.add("");
            lineas.addAll(ejecuciones);
            Files.createDirectories(SALIDA);
            Files.write(SALIDA.resolve(escenario + ".md"), lineas, StandardCharsets.UTF_8);
        }

        private static String cargaDelEquipo() {
            Path carga = Path.of("/proc/loadavg");
            try {
                return Files.isReadable(carga)
                        ? Stream.of(Files.readString(carga).split(" "))
                                .limit(3)
                                .reduce((a, b) -> a + " " + b)
                                .orElse("?")
                        : "?";
            } catch (IOException e) {
                return "?";
            }
        }
    }
}
