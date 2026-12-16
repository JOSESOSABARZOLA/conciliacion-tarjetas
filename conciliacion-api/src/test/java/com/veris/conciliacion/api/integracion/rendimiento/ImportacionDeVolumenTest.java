package com.veris.conciliacion.api.integracion.rendimiento;

import static com.veris.conciliacion.api.integracion.rendimiento.CampanaDeVolumen.comprobarElEquipo;
import static com.veris.conciliacion.api.integracion.rendimiento.CampanaDeVolumen.heap;
import static com.veris.conciliacion.api.integracion.rendimiento.CampanaDeVolumen.mediana;
import static com.veris.conciliacion.api.integracion.rendimiento.CampanaDeVolumen.medir;
import static com.veris.conciliacion.api.integracion.rendimiento.CampanaDeVolumen.miles;
import static com.veris.conciliacion.api.integracion.rendimiento.CampanaDeVolumen.porSegundo;
import static com.veris.conciliacion.api.integracion.rendimiento.CampanaDeVolumen.rango;
import static com.veris.conciliacion.api.integracion.rendimiento.CampanaDeVolumen.segundos;
import static com.veris.conciliacion.api.integracion.rendimiento.CampanaDeVolumen.tamanos;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.veris.conciliacion.api.integracion.BaseDeDatosDePrueba;
import com.veris.conciliacion.api.integracion.ConfiguracionDePrueba;
import com.veris.conciliacion.api.integracion.corrida.EscenarioDeConciliacion;
import com.veris.conciliacion.api.integracion.ingesta.ArchivosSinteticos;
import com.veris.conciliacion.api.integracion.rendimiento.CampanaDeVolumen.Ejecucion;
import com.veris.conciliacion.api.integracion.rendimiento.CampanaDeVolumen.Informe;
import com.veris.conciliacion.api.integracion.rendimiento.CampanaDeVolumen.Medida;
import com.veris.conciliacion.api.integracion.rendimiento.CampanaDeVolumen.Medido;
import com.veris.conciliacion.api.sinteticos.GeneradorDeVolumen;
import com.veris.conciliacion.api.sinteticos.GeneradorDeVolumen.Archivos;
import com.veris.conciliacion.api.sinteticos.GeneradorDeVolumen.Escenario;
import com.veris.conciliacion.api.sinteticos.GeneradorDeVolumen.Pedido;
import com.veris.conciliacion.api.sinteticos.VolumenSintetico;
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
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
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
 * sintéticos. Los límites de entrada y el bloque son los de {@code .env.example}. Solo VOL-04 (b) (AP-354) los sube, y
 * solo en esta prueba: con {@code -Dcampana.entrada.filas} y {@code -Dcampana.entrada.descomprimido}, que cambian a la
 * vez la configuración de la aplicación de prueba y la lectura aislada. Sin ellas, VOL-04 (b) no corre.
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

    /**
     * Los de {@code .env.example}: filas por hoja con la cabecera, bytes por archivo y límites del ZIP. Las filas y lo
     * descomprimido solo cambian para VOL-04 (b), con sus propiedades (AP-354).
     */
    private static final int LIMITE_DE_FILAS = Integer.getInteger("campana.entrada.filas", 65_536);

    private static final long TAMANO_MAXIMO = 20_971_520L;
    private static final long DESCOMPRIMIDO_MAXIMO = Long.getLong("campana.entrada.descomprimido", 67_108_864L);
    private static final int RELACION_MAXIMA = 100;

    /** VOL-04 (b): los dos límites subidos en esta prueba, nunca en la aplicación (AP-354). */
    private static final boolean LIMITES_SUBIDOS = System.getProperty("campana.entrada.filas") != null
            && System.getProperty("campana.entrada.descomprimido") != null;

    /** VOL-02 (b): el tamaño máximo de un archivo, subido solo en esta prueba, nunca en la aplicación (AP-389). */
    private static final Long TAMANO_SUBIDO = Long.getLong("campana.entrada.tamano");

    /** VOL-02 (b): los vales de cada uno de los tres Excel que se procesan (AP-389). */
    private static final int VALES_POR_ARCHIVO = Integer.getInteger("campana.vales-por-archivo", 60_000);

    private static final int ARCHIVOS_QUE_SE_PROCESAN = 3;

    private static final int REPETICIONES = Integer.getInteger("campana.repeticiones", 3);
    private static final int CALENTAMIENTO = Integer.getInteger("campana.calentamiento", 10_000);
    private static final boolean CON_LIMITE = Boolean.parseBoolean(System.getProperty("campana.con-limite", "true"));

    private static final Duration ESPERA = Duration.ofMinutes(20);
    private static final Path SALIDA = Path.of("target", "campana-1");
    private static final String FORMATO_XLSX = "xlsx";
    private static final AtomicInteger EJECUCIONES = new AtomicInteger();

    @DynamicPropertySource
    static void baseDeDatos(DynamicPropertyRegistry registro) {
        BaseDeDatosDePrueba.registrar(registro);
        // Las propiedades dinámicas mandan sobre las de @SpringBootTest: solo para VOL-04 (b) y VOL-02 (b)
        if (System.getProperty("campana.entrada.filas") != null) {
            registro.add("conciliacion.entrada.filas", () -> LIMITE_DE_FILAS);
        }
        if (System.getProperty("campana.entrada.descomprimido") != null) {
            registro.add("conciliacion.entrada.zip.descomprimido", () -> DESCOMPRIMIDO_MAXIMO);
        }
        if (TAMANO_SUBIDO != null) {
            registro.add("conciliacion.entrada.tamano", () -> TAMANO_SUBIDO);
        }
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

    @BeforeEach
    void comprobarQueEsLaBaseDelContenedor() {
        CampanaDeVolumen.comprobarQueEsLaBaseDelContenedor(jdbc);
    }

    @Test
    @DisplayName("VOL-01 Reporte válido por tamaño: recepción, lectura, validación e inserción")
    void vol01ReporteValido() throws IOException {
        Informe informe = informe("VOL-01");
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
                    porSegundo(filas, ejecuciones, e -> e.total(total)),
                    heap(ejecuciones));
        }
        informe.escribir();
    }

    @Test
    @DisplayName("VOL-02 Entrega válida por tamaño: recepción, lectura de los 3 .xls y validación")
    void vol02EntregaValida() throws IOException {
        Informe informe = informe("VOL-02");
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
                    porSegundo(vales, ejecuciones, e -> e.total(total)),
                    heap(ejecuciones));
        }
        informe.escribir();
    }

    @Test
    @DisplayName(
            "VOL-02 (b) Entrega como la real (cuatro .xls con su .txt) de 60.000 vales por archivo, con los límites"
                    + " subidos solo en la prueba: recepción, lectura y validación (AP-389)")
    void vol02bEntregaComoLaReal() throws IOException {
        assumeTrue(
                TAMANO_SUBIDO != null && System.getProperty("campana.entrada.descomprimido") != null,
                "VOL-02 (b) solo corre con -Dcampana.entrada.tamano y -Dcampana.entrada.descomprimido (AP-389)");
        Informe informe = new Informe(
                SALIDA,
                "VOL-02b",
                "Repeticiones: " + REPETICIONES + "; una entrega de " + miles(ARCHIVOS_QUE_SE_PROCESAN * 3_000)
                        + " vales de calentamiento, que no cuenta. La entrega trae los cuatro Excel (DI no se procesa,"
                        + " AP-253) y la copia en texto de cada uno, como la real (AP-388). Límites subidos solo en la"
                        + " prueba (AP-389): " + TAMANO_SUBIDO + " bytes por archivo y " + DESCOMPRIMIDO_MAXIMO
                        + " bytes descomprimidos en el ZIP. Heap máximo de la JVM: "
                        + (Runtime.getRuntime().maxMemory() >> 20) + " MB.");
        recibirEntregaComoLaReal(ARCHIVOS_QUE_SE_PROCESAN * 3_000);
        List<String> total = List.of("Recepción", "Validación");
        informe.cabecera(
                "Vales por `.xls`",
                "Vales",
                "Tamaño del ZIP",
                "Recepción",
                "Lectura de los 3 `.xls`",
                "Validación",
                "Total",
                "Vales/s",
                "Pico de heap");
        int vales = VALES_POR_ARCHIVO * ARCHIVOS_QUE_SE_PROCESAN;
        List<Ejecucion> ejecuciones = new ArrayList<>();
        for (int n = 0; n < REPETICIONES; n++) {
            ejecuciones.add(informe.anotar(vales, recibirEntregaComoLaReal(vales)));
        }
        informe.fila(
                miles(VALES_POR_ARCHIVO),
                miles(vales),
                mediana(ejecuciones, e -> Long.parseLong(e.datos().get("kb"))) + " KB",
                segundos(ejecuciones, "Recepción"),
                segundos(ejecuciones, "Lectura"),
                segundos(ejecuciones, "Validación"),
                segundos(ejecuciones, e -> e.total(total)),
                porSegundo(vales, ejecuciones, e -> e.total(total)),
                heap(ejecuciones));
        informe.escribir();
    }

    @Test
    @DisplayName("VOL-03 Rechazos con volumen: cuánto tarda, con qué memoria y sin dejar nada cargado a medias")
    void vol03Rechazos() throws IOException {
        Informe informe = informe("VOL-03");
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
        Informe informe = informe("VOL-04");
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
    @DisplayName("VOL-04 (b) Reporte de 100.000 filas con los límites subidos solo en la prueba: el proceso completo")
    void vol04bReporteDeCienMilConLosLimitesSubidos() throws IOException {
        assumeTrue(
                LIMITES_SUBIDOS,
                "VOL-04 (b) solo corre con -Dcampana.entrada.filas y -Dcampana.entrada.descomprimido (AP-354)");
        Informe informe = new Informe(
                SALIDA,
                "VOL-04b",
                "Repeticiones: " + REPETICIONES + "; calentamiento de " + miles(CALENTAMIENTO)
                        + " filas, que no cuenta. Límites subidos solo en la prueba (AP-354): " + miles(LIMITE_DE_FILAS)
                        + " filas por hoja y " + DESCOMPRIMIDO_MAXIMO + " bytes descomprimidos por parte.");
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
        int filas = tamanos(new int[] {100_000})[0];
        List<Ejecucion> ejecuciones = new ArrayList<>();
        for (int n = 0; n < REPETICIONES; n++) {
            ejecuciones.add(informe.anotar(filas, cargarReporte(Escenario.VALIDO, filas)));
        }
        informe.fila(
                miles(filas),
                mediana(ejecuciones, e -> Long.parseLong(e.datos().get("kb"))) + " KB",
                segundos(ejecuciones, "Recepción"),
                segundos(ejecuciones, "Lectura"),
                segundos(ejecuciones, "Validación"),
                segundos(ejecuciones, "Inserción"),
                segundos(ejecuciones, e -> e.total(total)),
                porSegundo(filas, ejecuciones, e -> e.total(total)),
                heap(ejecuciones));
        informe.escribir();
    }

    @Test
    @DisplayName("VOL-05 Partidas repetidas en el cruce, frente al válido del mismo tamaño")
    void vol05PartidasRepetidas() throws IOException {
        Informe informe = informe("VOL-05");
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
        comprobarElEquipo(SALIDA);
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
        comprobarElEquipo(SALIDA);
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

    /** VOL-02 (b): recibe, lee aparte y valida una entrega como la real; los tres Excel que se procesan, validados. */
    private Ejecucion recibirEntregaComoLaReal(int vales) {
        comprobarElEquipo(SALIDA);
        Path entrega =
                SALIDA.resolve("ejecucion-" + EJECUCIONES.incrementAndGet()).resolve("entrega-como-la-real.zip");
        try {
            Files.createDirectories(entrega.getParent());
            Files.write(
                    entrega,
                    VolumenSintetico.generarComoLaReal(
                                    Path.of(ConfiguracionDePrueba.RUTA_PACKS),
                                    ArchivosSinteticos.nuevoCorte(),
                                    ArchivosSinteticos.nuevaSemilla(),
                                    vales,
                                    0,
                                    0)
                            .zip());
            LOG.info("MEDICION generada la entrega como la real con {} vales: {} KB", vales, tamano(entrega) >> 10);
            Map<String, Medida> etapas = new LinkedHashMap<>();
            Medido<Long> recibido = medir("recepción", () -> recibir(entrega, TipoInsumo.LIQUIDACION));
            etapas.put("Recepción", recibido.medida());
            Medido<Integer> leidas = medir("lectura", () -> leerEntrega(entrega));
            etapas.put("Lectura", leidas.medida());
            Medido<EstadoArchivo> validado = medir("validación", () -> ingesta.validar(recibido.valor()));
            etapas.put("Validación", validado.medida());
            assertThat(validado.valor()).as(motivo(recibido.valor())).isEqualTo(EstadoArchivo.VALIDADO);
            assertThat(hijos(recibido.valor(), "VALIDADO")).isEqualTo(ARCHIVOS_QUE_SE_PROCESAN);
            assertThat(leidas.valor()).isGreaterThanOrEqualTo(vales);
            return new Ejecucion(
                    etapas,
                    Map.of(
                            "kb", Long.toString(tamano(entrega) >> 10),
                            "vales", Integer.toString(vales),
                            "filas leídas", Integer.toString(leidas.valor())));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            try {
                Files.deleteIfExists(entrega);
            } catch (IOException e) {
                LOG.warn("MEDICION no se pudo borrar {}", entrega, e);
            }
        }
    }

    /**
     * Recibe y valida lo que se espera rechazado: la entrega si es {@code DESCUADRADO}, el reporte si no. Comprueba que
     * queda rechazado con su motivo y que no deja nada cargado.
     */
    private Ejecucion rechazar(Escenario escenario, int filas) {
        comprobarElEquipo(SALIDA);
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
        comprobarElEquipo(SALIDA);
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
                String nombre = Path.of(miembro.getName()).getFileName().toString();
                // Solo los Excel que la aplicación procesa: ni las copias en texto ni DI (AP-253) de VOL-02 (b)
                if (miembro.isDirectory() || !esExcelQueSeProcesa(nombre)) {
                    continue;
                }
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

    private static boolean esExcelQueSeProcesa(String nombre) {
        String mayusculas = nombre.toUpperCase(Locale.ROOT);
        return mayusculas.endsWith(".XLS") && !mayusculas.contains("_DI.");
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

    /** El informe de un escenario en {@code target/campana-1/}. */
    private static Informe informe(String escenario) {
        return new Informe(
                SALIDA,
                escenario,
                "Repeticiones: " + REPETICIONES + "; calentamiento de " + miles(CALENTAMIENTO)
                        + " filas, que no cuenta.");
    }

    private static String algoCargado(List<Ejecucion> ejecuciones) {
        return ejecuciones.stream().allMatch(e -> e.datos().get("cargado").equals("0")) ? "No" : "Sí";
    }
}
