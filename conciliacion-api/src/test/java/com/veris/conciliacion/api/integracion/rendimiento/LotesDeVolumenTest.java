package com.veris.conciliacion.api.integracion.rendimiento;

import static com.veris.conciliacion.api.integracion.rendimiento.CampanaDeVolumen.centesimas;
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

import com.veris.conciliacion.api.integracion.BaseDeDatosDePrueba;
import com.veris.conciliacion.api.integracion.ConfiguracionDePrueba;
import com.veris.conciliacion.api.integracion.corrida.EscenarioDeConciliacion;
import com.veris.conciliacion.api.integracion.ingesta.ArchivosSinteticos;
import com.veris.conciliacion.api.integracion.rendimiento.CampanaDeVolumen.Ejecucion;
import com.veris.conciliacion.api.integracion.rendimiento.CampanaDeVolumen.Informe;
import com.veris.conciliacion.api.integracion.rendimiento.CampanaDeVolumen.Medida;
import com.veris.conciliacion.api.integracion.rendimiento.CampanaDeVolumen.Medido;
import com.veris.conciliacion.api.sinteticos.VolumenSintetico;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaService;
import com.veris.conciliacion.batch.aplicacion.corrida.Etapa;
import com.veris.conciliacion.batch.aplicacion.exportacion.ExportacionService;
import com.veris.conciliacion.batch.aplicacion.exportacion.ExportacionService.Solicitud;
import com.veris.conciliacion.batch.aplicacion.ingesta.EntradaArchivo;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaService;
import com.veris.conciliacion.batch.aplicacion.ingesta.OrigenArchivo;
import com.veris.conciliacion.batch.aplicacion.ingesta.ResultadoRecepcion;
import com.veris.conciliacion.batch.aplicacion.ingesta.TipoInsumo;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.postgresql.PGConnection;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Campaña 2 del PROMPT 22.2 (AP-342): la corrida y la persistencia con volumen, VOL-06 a VOL-10, según
 * {@code 12-PLAN-PRUEBAS-VOLUMEN.md} §6.2 y {@code 14-RENDIMIENTO-PROCESAMIENTO-LOTES.md} §2. Deja sus cifras en
 * {@code target/campana-2/}.
 *
 * <p>No corre con {@code mvn verify}: se pide con {@code -Drendimiento=true} y un escenario por ejecución de Maven, para
 * que cada uno use un contenedor nuevo. VOL-06 y VOL-07 son la misma corrida, con un tamaño y un bloque por ejecución:
 * {@code -Dcampana.vales} y {@code -Dcampana.bloque}, que solo cambia el bloque en esta prueba. Datos sintéticos.
 *
 * <p>Propiedades para una verificación pequeña: {@code campana.vales}, {@code campana.repeticiones},
 * {@code campana.calentamiento} (vales) y {@code campana.tamanos} (filas de VOL-08, separadas por comas).
 *
 * <p>La corrección de HV-07 y HV-08 (AP-343) añade dos escenarios: las sentencias más largas, con
 * {@code -Dmedicion.consultas=true}, y la base que no responde, con {@code -Dcampana.espera-base} y
 * {@code -Dcampana.pausa}.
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
            ConfiguracionDePrueba.ENTRADA_RELACION
        })
@DisplayName("Campaña 2: corrida y persistencia con volumen (PROMPT 22.2; VOL-06 a VOL-10)")
class LotesDeVolumenTest {

    private static final Logger LOG = LoggerFactory.getLogger(LotesDeVolumenTest.class);

    /** El de {@code .env.example}; VOL-07 pide 250 y 5.000 con {@code -Dcampana.bloque}, solo en esta prueba. */
    private static final int BLOQUE = Integer.getInteger("campana.bloque", 1_000);

    private static final int REPETICIONES = Integer.getInteger("campana.repeticiones", 3);
    private static final int CALENTAMIENTO = Integer.getInteger("campana.calentamiento", 3_000);

    /** El reporte se queda por debajo del límite de filas y del de descompresión (documento 13, §3.6). */
    private static final int MAXIMO_DEL_REPORTE = 65_000;

    private static final int PARTIDAS_SIN_VALE_CON_EL_MAXIMO = 5_000;
    private static final int PARTIDAS_SIN_VALE_POR_CADA = 72;
    private static final int PARTIDAS_SIN_VALE_DE_CADA = 5;

    /** Parada: una corrida de más de 20 minutos (propuesta de la campaña 2). */
    private static final Duration ESPERA = Duration.ofMinutes(20);

    /** Como el panel: el estado de la corrida cada 100 ms, igual que {@link EscenarioDeConciliacion}. */
    private static final Duration SEGUIMIENTO = Duration.ofMillis(100);

    /** PostgreSQL publica las estadísticas de una sesión inactiva a los 10 s como mucho. */
    private static final Duration ESTADISTICAS = Duration.ofSeconds(11);

    private static final Duration PAUSA = Duration.ofSeconds(60);

    /**
     * HV-08 (AP-343): la espera máxima de la base, en segundos, solo en esta prueba, con {@code -Dcampana.espera-base};
     * sin ella, la de la aplicación. La pausa de HV-08, con {@code -Dcampana.pausa}, tiene que pasarla.
     */
    private static final String ESPERA_DE_LA_BASE = System.getProperty("campana.espera-base");

    private static final Duration PAUSA_HV08 = Duration.ofSeconds(Integer.getInteger("campana.pausa", 90));

    /** HV-08: tras volver la base, la corrida tiene que quedar FALLIDA en este tiempo como mucho. */
    private static final Duration TRAS_VOLVER_LA_BASE = Duration.ofSeconds(30);

    /** HV-08: parada si una sentencia tarda más: el margen de 300 s sería menor de 5 veces. */
    private static final long SENTENCIA_MAXIMA_MS = 60_000;

    private static final int SENTENCIAS = 10;
    private static final int TEXTO_DE_LA_SENTENCIA = 160;
    private static final LocalDate FECHA_CONTABLE = LocalDate.of(2026, 12, 3);
    private static final Duration RETRASO_DEL_FALLO = Duration.ofSeconds(Integer.getInteger("campana.retraso", 5));
    private static final String IMAGEN = "postgres:18.7";
    private static final String CONTENEDOR_LOCAL = "conciliacion-postgres-1";
    private static final Path SALIDA = Path.of("target", "campana-2");
    private static final String TABLA_DE_LABORATORIO = "conciliacion.laboratorio_insercion";
    private static final int LOTE_JDBC = 1_000;
    private static final String COLUMNAS = "archivo_id, nro_linea, lote, autorizacion, voucher, fecha, valor,"
            + " asiento_erp, perfil_contable, valores_originales, identidad_hash";
    private static final String INSERTAR = "INSERT INTO " + TABLA_DE_LABORATORIO + " (" + COLUMNAS
            + ") VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS jsonb), ?)";
    private static final String EN_EJECUCION = "EN_EJECUCION";
    private static final String COMPLETADA = "COMPLETADA";
    private static final String ABIERTO = "estado NOT IN ('RESUELTO_MATCH','RESUELTO_SOBRANTE','DESCARTADO')";

    @DynamicPropertySource
    static void baseDeDatos(DynamicPropertyRegistry registro) {
        BaseDeDatosDePrueba.registrar(registro);
        registro.add("conciliacion.corrida.bloque", () -> BLOQUE);
        if (ESPERA_DE_LA_BASE != null) {
            registro.add("conciliacion.base.espera-maxima", () -> ESPERA_DE_LA_BASE);
        }
        // Una entrega de 60.000 vales por Excel pasa los límites actuales: se suben solo en la prueba (AP-389)
        if (System.getProperty("campana.entrada.tamano") != null) {
            registro.add("conciliacion.entrada.tamano", () -> Long.getLong("campana.entrada.tamano"));
        }
        if (System.getProperty("campana.entrada.descomprimido") != null) {
            registro.add("conciliacion.entrada.zip.descomprimido", () -> Long.getLong("campana.entrada.descomprimido"));
        }
    }

    @Autowired
    private IngestaService ingesta;

    @Autowired
    private CorridaService corridas;

    @Autowired
    private UsuarioQueryService usuarios;

    @Autowired
    private ExportacionService exportaciones;

    @Autowired
    private JdbcTemplate jdbc;

    private EscenarioDeConciliacion escenarios;

    /** Un corte con su entrega validada y su reporte cargado, y lo que se espera de su corrida. */
    private record Corte(long id, int vales, int conPartida, int partidas) {}

    /** Una corrida seguida hasta el final: su estado, cuánto tardó y cuántas veces se consultó su estado. */
    private record Seguida(long corrida, String estado, long milisegundos, int consultas) {}

    @BeforeEach
    void comprobarQueEsLaBaseDelContenedor() {
        CampanaDeVolumen.comprobarQueEsLaBaseDelContenedor(jdbc);
        escenarios = new EscenarioDeConciliacion(ingesta, corridas, usuarios, jdbc);
    }

    @Test
    @DisplayName("VOL-06 y VOL-07 Corrida por tamaño y por bloque: cada paso de los dos jobs, transacciones y memoria")
    void vol06y07Corrida() throws IOException {
        int vales = Integer.getInteger("campana.vales", 72_000);
        Informe informe = informe(
                "corrida-" + vales + "-bloque-" + BLOQUE,
                "Bloque de la corrida: " + miles(BLOQUE) + ". Repeticiones: " + REPETICIONES + "; calentamiento de "
                        + miles(CALENTAMIENTO) + " vales, que no cuenta.");
        informe.cabecera(
                "Vales",
                "Bloque",
                "`NORMALIZAR`",
                "`CALCULAR`",
                "`CONTROLAR` (prep.)",
                "`CRUZAR`",
                "`CLASIFICAR`",
                "`CONTROLAR` (conc.)",
                "Preparación",
                "Conciliación",
                "Total",
                "Vales/s",
                "Transacciones",
                "Pico de heap",
                "¿Cuadra?");
        try {
            conciliarMidiendo(prepararCorte(CALENTAMIENTO));
            List<Ejecucion> ejecuciones = new ArrayList<>();
            for (int n = 0; n < REPETICIONES; n++) {
                ejecuciones.add(informe.anotar(vales, conciliarMidiendo(prepararCorte(vales))));
            }
            informe.fila(
                    miles(vales),
                    miles(BLOQUE),
                    segundos(ejecuciones, "prep. NORMALIZAR"),
                    segundos(ejecuciones, "prep. CALCULAR"),
                    segundos(ejecuciones, "prep. CONTROLAR"),
                    segundos(ejecuciones, "conc. CRUZAR"),
                    segundos(ejecuciones, "conc. CLASIFICAR"),
                    segundos(ejecuciones, "conc. CONTROLAR"),
                    segundos(ejecuciones, "Preparación"),
                    segundos(ejecuciones, "Conciliación"),
                    segundos(ejecuciones, LotesDeVolumenTest::total),
                    porSegundo(vales, ejecuciones, LotesDeVolumenTest::total),
                    "%s (%s)"
                            .formatted(
                                    miles(mediana(ejecuciones, e -> e.dato("transacciones"))),
                                    rango(ejecuciones, e -> e.dato("transacciones"))),
                    heap(ejecuciones),
                    "Sí, " + ejecuciones.size() + " de " + ejecuciones.size());
            Map<String, String> forma = ejecuciones.getFirst().datos();
            informe.nota("Forma: %s vales, %s con su cuenta por cobrar y %s cuentas por cobrar en el reporte."
                    .formatted(miles(vales), forma.get("con partida"), forma.get("partidas")));
        } finally {
            informe.escribir();
        }
    }

    @Test
    @DisplayName("VOL-08 Formas de insertar en una tabla de laboratorio: una por fila, lote JDBC, lote reescrito, COPY")
    void vol08FormasDeInsertar() throws IOException, SQLException {
        Informe informe = informe(
                "VOL-08",
                "Repeticiones: " + REPETICIONES + "; calentamiento de 10.000 filas con cada forma, que no cuenta.");
        informe.cabecera("Filas", "(a) Una por fila", "(b) Lote JDBC", "(c) Lote reescrito", "(d) `COPY`");
        String url = BaseDeDatosDePrueba.propiedades().get("spring.datasource.url");
        String reescrita = url + (url.contains("?") ? "&" : "?") + "reWriteBatchedInserts=true";
        try (Connection normal = conexionDuena(url);
                Connection reescritos = conexionDuena(reescrita)) {
            crearLaTablaDeLaboratorio(normal);
            Map<String, Insercion> formas = new LinkedHashMap<>();
            formas.put("(a)", filas -> unaPorFila(normal, filas));
            formas.put("(b)", filas -> enLotes(normal, filas));
            formas.put("(c)", filas -> enLotes(reescritos, filas));
            formas.put("(d)", filas -> copiar(normal, filas));
            List<Object[]> calentamiento = filasDeLaboratorio(10_000, 0);
            formas.values().forEach(forma -> insertar(normal, forma, calentamiento));
            for (int filas : tamanos(new int[] {10_000, 50_000, 100_000})) {
                List<Object[]> datos = filasDeLaboratorio(filas, filas);
                List<String> celdas = new ArrayList<>(List.of(miles(filas)));
                for (Map.Entry<String, Insercion> forma : formas.entrySet()) {
                    List<Ejecucion> ejecuciones = new ArrayList<>();
                    for (int n = 0; n < REPETICIONES; n++) {
                        Medida medida = insertar(normal, forma.getValue(), datos);
                        ejecuciones.add(informe.anotar(filas, new Ejecucion(Map.of(forma.getKey(), medida), Map.of())));
                    }
                    celdas.add("%s filas/s; %s"
                            .formatted(
                                    porSegundo(filas, ejecuciones, e -> e.ms(forma.getKey())),
                                    segundos(ejecuciones, forma.getKey())));
                }
                informe.fila(celdas.toArray(String[]::new));
            }
            informe.nota("Tabla de laboratorio con las columnas principales de las cuentas por cobrar (texto,"
                    + " `NUMERIC(14,2)`, fecha y JSONB) y solo su clave primaria; una transacción por inserción;"
                    + " lotes de " + miles(LOTE_JDBC) + ". El contenedor corre con `fsync=off`, como todas las"
                    + " pruebas: confirmar cuesta menos que en un servidor real.");
        } finally {
            try (Connection normal = conexionDuena(url);
                    Statement orden = normal.createStatement()) {
                orden.execute("DROP TABLE IF EXISTS " + TABLA_DE_LABORATORIO);
            }
            informe.escribir();
        }
    }

    @Test
    @DisplayName("VOL-09 (a) Cortar las sesiones de la aplicación durante CRUZAR y relanzar")
    void vol09CortarLasSesiones() throws IOException {
        recuperacion("VOL-09-cortar", "`pg_terminate_backend`", () -> {
            try {
                return "sesiones cortadas: " + BaseDeDatosDePrueba.cortarSesiones(BaseDeDatosDePrueba.ROL_APLICACION);
            } catch (SQLException e) {
                throw new IllegalStateException(e);
            }
        });
    }

    @Test
    @DisplayName("VOL-09 (b) Pausar el contenedor 60 s durante CRUZAR y relanzar si hace falta")
    void vol09PausarElContenedor() throws IOException {
        recuperacion("VOL-09-pausar", "`docker pause` de 60 s", () -> {
            try {
                BaseDeDatosDePrueba.pausar(PAUSA);
                return "contenedor pausado " + PAUSA.toSeconds() + " s";
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
        });
    }

    @Test
    @DisplayName("HV-08 Las sentencias más largas, de la recepción de la entrega al archivo para el ERP (AP-343)")
    void hv08SentenciasMasLargas() throws IOException, SQLException {
        int vales = Integer.getInteger("campana.vales", 99_000);
        Informe informe = informe(
                "HV-08-sentencias",
                "Una ejecución de %s vales, del rol de la aplicación: recepción y validación de la entrega, carga del"
                                .formatted(miles(vales))
                        + " reporte, preparación, conciliación y archivo para el ERP. Bloque de la corrida: "
                        + miles(BLOQUE) + ".");
        informe.cabecera("Sentencia, sin valores", "Veces", "La más larga", "Todas");
        List<BaseDeDatosDePrueba.Sentencia> sentencias;
        try {
            BaseDeDatosDePrueba.reiniciarSentencias();
            Medido<Long> medido = medir("de la entrega al archivo", () -> {
                Corte corte = prepararCorte(vales);
                long corrida = escenarios.conciliar(corte.id(), ESPERA);
                assertThat(escenarios.estado(corrida))
                        .as("Parada: la corrida no terminó")
                        .isEqualTo(COMPLETADA);
                exportaciones.generar(
                        new Solicitud(corte.id(), FECHA_CONTABLE, List.of(ExportacionService.PLANTILLA_CXC), true),
                        usuarios.idDelSistema());
                return corrida;
            });
            sentencias = BaseDeDatosDePrueba.sentenciasMasLargas(SENTENCIAS);
            informe.anotar(
                    vales,
                    new Ejecucion(
                            Map.of("De la entrega al archivo", medido.medida()),
                            Map.of("corrida", Long.toString(medido.valor()))));
            sentencias.forEach(sentencia -> informe.fila(
                    "`" + abreviar(sentencia.texto()) + "`",
                    miles(sentencia.veces()),
                    centesimas(sentencia.maximoMs()) + " s",
                    centesimas(sentencia.totalMs()) + " s"));
            informe.nota("De la entrega al archivo: %s s; corrida %d. La espera máxima que se fija es la de una sola"
                            .formatted(centesimas(medido.medida().milisegundos()), medido.valor())
                    + " sentencia: el tiempo de «La más larga».");
        } finally {
            informe.escribir();
        }
        assertThat(sentencias).as("Parada: no hay sentencias medidas").isNotEmpty();
        assertThat(sentencias.getFirst().maximoMs())
                .as("Parada: una sentencia tardó más de 60 s; el margen de 300 s sería menor de 5 veces")
                .isLessThanOrEqualTo(SENTENCIA_MAXIMA_MS);
    }

    @Test
    @DisplayName("HV-08 La base no responde más que la espera máxima durante CRUZAR: la corrida queda FALLIDA al volver"
            + " y se relanza (AP-343)")
    void hv08LaBaseNoResponde() throws IOException {
        assertThat(ESPERA_DE_LA_BASE)
                .as("Parada: HV-08 se pide con -Dcampana.espera-base, más corta que la pausa")
                .isNotNull();
        assertThat(Duration.ofSeconds(Long.parseLong(ESPERA_DE_LA_BASE)))
                .as("Parada: la pausa tiene que pasar la espera máxima")
                .isLessThan(PAUSA_HV08);
        recuperacion(
                "HV-08-sin-respuesta",
                "`docker pause` de %d s con %s s de espera máxima".formatted(PAUSA_HV08.toSeconds(), ESPERA_DE_LA_BASE),
                () -> {
                    try {
                        BaseDeDatosDePrueba.pausar(PAUSA_HV08);
                        return "contenedor pausado " + PAUSA_HV08.toSeconds() + " s";
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException(e);
                    }
                },
                (tras, motivo) -> {
                    assertThat(tras.estado())
                            .as("La corrida no quedó FALLIDA al volver la base")
                            .isEqualTo("FALLIDA");
                    assertThat(motivo)
                            .as("El motivo no dice que se perdió la conexión (HV-07)")
                            .contains("se perdió la conexión con la base de datos")
                            .endsWith("Lance otra corrida del corte cuando la base responda");
                    assertThat(Duration.ofMillis(tras.milisegundos()))
                            .as("La corrida no quedó FALLIDA en los 30 s siguientes a volver la base")
                            .isLessThanOrEqualTo(PAUSA_HV08.plus(TRAS_VOLVER_LA_BASE));
                });
    }

    @Test
    @DisplayName("VOL-10 Idempotencia: la misma entrega y el mismo reporte dos veces, y relanzar una corrida terminada")
    void vol10Idempotencia() throws IOException {
        int vales = Integer.getInteger("campana.vales", 9_000);
        Informe informe = informe("VOL-10", "Una ejecución de cada caso. Bloque de la corrida: " + miles(BLOQUE) + ".");
        informe.cabecera("Caso", "Respuesta", "¿Quedó algo duplicado?");
        try {
            comprobarElEquipo(SALIDA);
            VolumenSintetico.Entrega entrega = generar(vales);
            long archivosAntes = contar("SELECT count(*) FROM archivos_ingestados");
            long zip = escenarios.recibirEntrega(entrega.zip());
            long archivosConLaEntrega = contar("SELECT count(*) FROM archivos_ingestados");
            ResultadoRecepcion otraEntrega =
                    recibirOtraVez("entrega-repetida.zip", TipoInsumo.LIQUIDACION, entrega.zip());
            long archivosDespues = contar("SELECT count(*) FROM archivos_ingestados");
            informe.fila(
                    "La misma entrega dos veces",
                    describir(otraEntrega, zip),
                    archivosDespues == archivosConLaEntrega
                            ? "No: siguen %d archivos registrados (el ZIP y sus 3 Excel)"
                                    .formatted(archivosConLaEntrega - archivosAntes)
                            : "**Sí**: %d archivos más".formatted(archivosDespues - archivosConLaEntrega));

            long reporte = escenarios.cargarReporte("reporte-de-volumen.xlsx", entrega.reporteBc());
            long partidas = contar("SELECT count(*) FROM partidas_abiertas_erp");
            long archivosConElReporte = contar("SELECT count(*) FROM archivos_ingestados");
            ResultadoRecepcion otroReporte =
                    recibirOtraVez("reporte-repetido.xlsx", TipoInsumo.PARTIDAS_ABIERTAS_ERP, entrega.reporteBc());
            boolean reporteDuplicado = contar("SELECT count(*) FROM partidas_abiertas_erp") != partidas
                    || contar("SELECT count(*) FROM archivos_ingestados") != archivosConElReporte;
            informe.fila(
                    "El mismo reporte dos veces",
                    describir(otroReporte, reporte),
                    reporteDuplicado
                            ? "**Sí**"
                            : "No: siguen %s cuentas por cobrar en la base".formatted(miles(partidas)));

            long corte = escenarios.corteDe(zip);
            long conciliacion = escenarios.conciliar(corte, ESPERA);
            assertThat(escenarios.estado(conciliacion)).isEqualTo(COMPLETADA);
            Map<String, Long> antes = situacion(corte);
            String respuesta = relanzar(corte, Etapa.CONCILIAR);
            Map<String, Long> despues = situacion(corte);
            informe.fila(
                    "Relanzar la conciliación `COMPLETADA`",
                    respuesta,
                    comparar(antes, despues, entrega.valesConPartida(), vales - entrega.valesConPartida()));
            String preparacion = relanzar(corte, Etapa.PREPARAR);
            informe.fila(
                    "Relanzar la preparación `COMPLETADA`",
                    preparacion,
                    comparar(despues, situacion(corte), entrega.valesConPartida(), vales - entrega.valesConPartida()));
            informe.nota("Forma: %s vales, %s con su cuenta por cobrar y %s cuentas por cobrar en el reporte."
                    .formatted(miles(vales), miles(entrega.valesConPartida()), miles(entrega.partidas())));
        } finally {
            informe.escribir();
        }
    }

    /** VOL-09: una corrida de conciliación con un fallo provocado cuando va por {@code CRUZAR}, y su relanzamiento. */
    private void recuperacion(String escenario, String forma, Supplier<String> fallo) throws IOException {
        recuperacion(escenario, forma, fallo, (tras, motivo) -> {});
    }

    /**
     * @param trasElFallo lo que se comprueba de la corrida tras el fallo y de su motivo, después de anotar la ejecución
     */
    private void recuperacion(
            String escenario, String forma, Supplier<String> fallo, BiConsumer<Seguida, String> trasElFallo)
            throws IOException {
        int vales = Integer.getInteger("campana.vales", 72_000);
        Informe informe =
                informe(escenario, "Bloque de la corrida: " + miles(BLOQUE) + ". Repeticiones: " + REPETICIONES + ".");
        informe.cabecera(
                "Forma del fallo",
                "Estado tras el fallo",
                "Cuánto tardó en terminar tras el fallo",
                "Lo que había al terminar esa corrida",
                "Relanzamiento",
                "Tiempo de relanzamiento",
                "¿Duplicados?",
                "¿Cuadra al final?");
        try {
            for (int n = 0; n < REPETICIONES; n++) {
                comprobarElContenedor();
                Corte corte = prepararCorte(vales);
                Seguida preparacion = seguir(lanzar(corte.id(), Etapa.PREPARAR));
                assertThat(preparacion.estado()).isEqualTo(COMPLETADA);
                escenarios.darPorPagadas(corte.id());
                long corrida = lanzar(corte.id(), Etapa.CONCILIAR);
                esperarElPaso(corrida, "CRUZAR");
                dormir(RETRASO_DEL_FALLO);
                comprobarElContenedor();
                Instant momento = Instant.now();
                String provocado = fallo.get();
                LOG.info("MEDICION fallo provocado en la corrida {}: {}", corrida, provocado);
                Seguida tras = seguir(corrida, momento);
                String motivo = motivoDelFallo(corrida);
                Map<String, Long> confirmado = situacion(corte.id());
                String relanzamiento;
                long relanzamientoMs = 0;
                long ultima = corrida;
                if (tras.estado().equals(COMPLETADA)) {
                    relanzamiento = "No hizo falta: la corrida terminó";
                } else {
                    int porPreparar = escenarios.archivosPorPreparar(corte.id());
                    relanzamiento = porPreparar > 0
                            ? "Preparar otra vez (%d archivos en `ERROR_PROCESO`) y conciliar".formatted(porPreparar)
                            : "Conciliar otra vez";
                    try {
                        Medido<Long> relanzada = medir("relanzamiento", () -> escenarios.conciliar(corte.id(), ESPERA));
                        ultima = relanzada.valor();
                        relanzamientoMs = relanzada.medida().milisegundos();
                    } catch (RuntimeException e) {
                        relanzamiento += ": no se lanza, `%s`, «%s»"
                                .formatted(e.getClass().getSimpleName(), e.getMessage());
                        ultima = 0;
                    }
                }
                String estadoFinal = ultima == 0 ? "sin relanzar" : escenarios.estado(ultima);
                Map<String, Long> fin = situacion(corte.id());
                boolean cuadra = ultima != 0 && estadoFinal.equals(COMPLETADA) && cuadra(ultima);
                boolean duplicados = fin.get("vales") != corte.vales()
                        || fin.get("con cruce y con error") > 0
                        || fin.get("cruces vivos") != corte.conPartida()
                        || fin.get("errores abiertos") != corte.vales() - corte.conPartida();
                informe.fila(
                        forma,
                        "`" + tras.estado() + "`" + (motivo.isEmpty() ? "" : ": " + motivo),
                        centesimas(tras.milisegundos()) + " s",
                        "%s cruces vivos y %s errores abiertos de %s vales"
                                .formatted(
                                        miles(confirmado.get("cruces vivos")),
                                        miles(confirmado.get("errores abiertos")),
                                        miles(corte.vales())),
                        relanzamiento + " → `" + estadoFinal + "`",
                        relanzamientoMs == 0 ? "—" : centesimas(relanzamientoMs) + " s",
                        duplicados ? "**Sí**: " + fin : "No",
                        cuadra ? "Sí" : "**No**");
                Map<String, Medida> etapas = new LinkedHashMap<>();
                etapas.put("Preparación", new Medida(preparacion.milisegundos(), 0, 0));
                etapas.put("Del fallo al final de la corrida", new Medida(tras.milisegundos(), 0, 0));
                etapas.put("Relanzamiento", new Medida(relanzamientoMs, 0, 0));
                informe.anotar(
                        corte.vales(),
                        new Ejecucion(
                                etapas,
                                Map.of(
                                        "corrida", Long.toString(corrida),
                                        "provocado", provocado,
                                        "estado tras el fallo", tras.estado(),
                                        "al terminar esa corrida", confirmado.toString(),
                                        "relanzamiento", relanzamiento,
                                        "al final", fin.toString())));
                trasElFallo.accept(tras, motivo);
                assertThat(duplicados)
                        .as("Parada: vales o cruces duplicados tras el relanzamiento: %s", fin)
                        .isFalse();
                assertThat(cuadra)
                        .as("Parada: la ecuación de control no cuadra")
                        .isTrue();
            }
            informe.nota("Forma: %s vales; el fallo se provoca %d s después de que `CRUZAR` empieza. El tiempo tras el"
                            .formatted(miles(vales), RETRASO_DEL_FALLO.toSeconds())
                    + " fallo cuenta desde que se provoca: con una pausa, la incluye.");
        } finally {
            informe.escribir();
        }
    }

    /** Prepara y concilia un corte, como el panel, midiendo cada corrida, sus pasos y sus transacciones. */
    private Ejecucion conciliarMidiendo(Corte corte) {
        dormir(ESTADISTICAS);
        long antes = transaccionesConfirmadas();
        Medido<Seguida[]> medido = medir("corridas", () -> {
            Seguida preparacion = seguir(lanzar(corte.id(), Etapa.PREPARAR));
            assertThat(preparacion.estado())
                    .as("Parada: la preparación no terminó en 20 minutos o falló")
                    .isEqualTo(COMPLETADA);
            escenarios.darPorPagadas(corte.id());
            Seguida conciliacion = seguir(lanzar(corte.id(), Etapa.CONCILIAR));
            assertThat(conciliacion.estado())
                    .as("Parada: la conciliación no terminó en 20 minutos o falló")
                    .isEqualTo(COMPLETADA);
            return new Seguida[] {preparacion, conciliacion};
        });
        dormir(ESTADISTICAS);
        // La consulta de antes y la de dar por pagadas, y las de seguimiento, no son de la corrida
        long transacciones =
                transaccionesConfirmadas() - antes - 2 - medido.valor()[0].consultas() - medido.valor()[1].consultas();
        Seguida preparacion = medido.valor()[0];
        Seguida conciliacion = medido.valor()[1];
        assertThat(cuadra(conciliacion.corrida()))
                .as("Parada: la ecuación de control no cuadra")
                .isTrue();
        Map<String, Object> conteos = conteos(conciliacion.corrida());
        assertThat(conteos)
                .as("Parada: los conteos no coinciden con la entrada")
                .containsEntry("total", corte.vales())
                .containsEntry("conciliadas", corte.conPartida())
                .containsEntry("errores", corte.vales() - corte.conPartida());
        Map<String, Medida> etapas = new LinkedHashMap<>();
        etapas.put("Corridas, con dar por pagadas", medido.medida());
        etapas.put("Preparación", new Medida(preparacion.milisegundos(), 0, 0));
        etapas.put("Conciliación", new Medida(conciliacion.milisegundos(), 0, 0));
        pasos(preparacion.corrida()).forEach((paso, ms) -> etapas.put("prep. " + paso, new Medida(ms, 0, 0)));
        pasos(conciliacion.corrida()).forEach((paso, ms) -> etapas.put("conc. " + paso, new Medida(ms, 0, 0)));
        return new Ejecucion(
                etapas,
                Map.of(
                        "transacciones", Long.toString(transacciones),
                        "con partida", miles(corte.conPartida()),
                        "partidas", miles(corte.partidas())));
    }

    private static long total(Ejecucion ejecucion) {
        return ejecucion.ms("Preparación") + ejecucion.ms("Conciliación");
    }

    /** Un corte nuevo con la forma de VOL-06: la entrega validada y su reporte cargado, que pasa a ser el vigente. */
    private Corte prepararCorte(int vales) {
        comprobarElEquipo(SALIDA);
        VolumenSintetico.Entrega entrega = generar(vales);
        long zip = escenarios.recibirEntrega(entrega.zip());
        escenarios.cargarReporte("reporte-de-volumen.xlsx", entrega.reporteBc());
        return new Corte(escenarios.corteDe(zip), vales, entrega.valesConPartida(), entrega.partidas());
    }

    /**
     * Dos de cada tres vales con su cuenta por cobrar y, por cada 72 vales, 5 cuentas por cobrar sin vale, como la
     * medición de 72.000 vales (PRU-01). Si el reporte pasara de 65.000 filas, se queda en 60.000 y 5.000.
     */
    private static VolumenSintetico.Entrega generar(int vales) {
        int conPartida = vales * 2 / 3;
        int sinVale = vales * PARTIDAS_SIN_VALE_DE_CADA / PARTIDAS_SIN_VALE_POR_CADA;
        if (conPartida + sinVale > MAXIMO_DEL_REPORTE) {
            sinVale = PARTIDAS_SIN_VALE_CON_EL_MAXIMO;
            conPartida = MAXIMO_DEL_REPORTE - sinVale;
        }
        return VolumenSintetico.generar(
                Path.of(ConfiguracionDePrueba.RUTA_PACKS),
                ArchivosSinteticos.nuevoCorte(),
                ArchivosSinteticos.nuevaSemilla(),
                vales,
                conPartida,
                sinVale);
    }

    private long lanzar(long corte, Etapa etapa) {
        return corridas.lanzar(EscenarioDeConciliacion.DINERS, corte, etapa, usuarios.idDelSistema())
                .corridaId();
    }

    private Seguida seguir(long corrida) {
        return seguir(corrida, Instant.now());
    }

    /**
     * Sigue la corrida hasta que deja de estar en ejecución, o hasta 20 minutos. Tras un fallo provocado, una consulta
     * puede encontrar su conexión cortada: se cuenta y se vuelve a intentar.
     */
    private Seguida seguir(long corrida, Instant inicio) {
        Instant limite = inicio.plus(ESPERA);
        int consultas = 0;
        String estado = EN_EJECUCION;
        while (estado.equals(EN_EJECUCION) && Instant.now().isBefore(limite)) {
            dormir(SEGUIMIENTO);
            consultas++;
            try {
                estado = escenarios.estado(corrida);
            } catch (DataAccessException e) {
                LOG.info(
                        "MEDICION seguimiento de la corrida {}: {}",
                        corrida,
                        e.getMostSpecificCause().getMessage());
            }
        }
        return new Seguida(
                corrida, estado, Duration.between(inicio, Instant.now()).toMillis(), consultas);
    }

    /** Espera a que el job de la corrida empiece el paso. */
    private void esperarElPaso(long corrida, String paso) {
        Instant limite = Instant.now().plus(ESPERA);
        while (Instant.now().isBefore(limite)) {
            Integer enCurso = jdbc.queryForObject(
                    "SELECT count(*) FROM batch_step_execution s"
                            + " JOIN batch_job_execution j ON j.job_execution_id = s.job_execution_id"
                            + " JOIN corridas c ON c.job_instance_id = j.job_instance_id"
                            + " WHERE c.id = ? AND s.step_name = ? AND s.status = 'STARTED'",
                    Integer.class,
                    corrida,
                    paso);
            if (enCurso != null && enCurso > 0) {
                return;
            }
            assertThat(escenarios.estado(corrida))
                    .as("La corrida terminó antes de llegar a %s", paso)
                    .isEqualTo(EN_EJECUCION);
            dormir(SEGUIMIENTO);
        }
        throw new AssertionError("Parada: la corrida no llegó a " + paso + " en 20 minutos");
    }

    /** Cuánto tardó cada paso del job de la corrida, según Spring Batch, en milisegundos. */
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

    private boolean cuadra(long corrida) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT (resultados->>'cuadra_conteo')::boolean AND (resultados->>'cuadra_monto')::boolean"
                        + " FROM corridas WHERE id = ?",
                Boolean.class,
                corrida));
    }

    private Map<String, Object> conteos(long corrida) {
        return jdbc.queryForMap(
                "SELECT (resultados->'conteos'->>'total')::int AS total,"
                        + " (resultados->'conteos'->>'conciliadas')::int AS conciliadas,"
                        + " (resultados->'conteos'->>'errores_abiertos')::int AS errores"
                        + " FROM corridas WHERE id = ?",
                corrida);
    }

    private String motivoDelFallo(long corrida) {
        String motivo = jdbc.queryForObject(
                "SELECT coalesce(resultados->>'motivo_fallo', '') FROM corridas WHERE id = ?", String.class, corrida);
        return motivo == null ? "" : motivo;
    }

    /** Los vales del corte y lo que hay de ellos en la base: cruces vivos, errores abiertos y las filas de cada uno. */
    private Map<String, Long> situacion(long corte) {
        return jdbc.queryForObject(
                "SELECT (SELECT count(*) FROM transacciones_canonicas WHERE corte_id = ?) AS vales,"
                        + " (SELECT count(*) FROM matches m JOIN transacciones_canonicas t ON t.id = m.transaccion_id"
                        + "   WHERE t.corte_id = ? AND m.estado IN ('PROPUESTO','CONFIRMADO')) AS vivos,"
                        + " (SELECT count(*) FROM matches m JOIN transacciones_canonicas t ON t.id = m.transaccion_id"
                        + "   WHERE t.corte_id = ?) AS cruces,"
                        + " (SELECT count(*) FROM errores_conciliacion WHERE corte_id = ? AND " + ABIERTO + ")"
                        + "   AS abiertos,"
                        + " (SELECT count(*) FROM errores_conciliacion WHERE corte_id = ?) AS errores,"
                        + " (SELECT count(*) FROM errores_conciliacion e JOIN matches m"
                        + "   ON m.transaccion_id = e.transaccion_id AND m.estado IN ('PROPUESTO','CONFIRMADO')"
                        + "   WHERE e.corte_id = ? AND e." + ABIERTO + ") AS ambos",
                (fila, n) -> {
                    Map<String, Long> situacion = new LinkedHashMap<>();
                    situacion.put("vales", fila.getLong("vales"));
                    situacion.put("cruces vivos", fila.getLong("vivos"));
                    situacion.put("filas de cruces", fila.getLong("cruces"));
                    situacion.put("errores abiertos", fila.getLong("abiertos"));
                    situacion.put("filas de errores", fila.getLong("errores"));
                    situacion.put("con cruce y con error", fila.getLong("ambos"));
                    return situacion;
                },
                corte,
                corte,
                corte,
                corte,
                corte,
                corte);
    }

    /** VOL-10: vuelve a lanzar una etapa ya completada y dice qué respondió el motor, sin suponerlo. */
    private String relanzar(long corte, Etapa etapa) {
        long corrida;
        try {
            corrida = lanzar(corte, etapa);
        } catch (RuntimeException e) {
            return "No se lanza: `%s`, «%s»".formatted(e.getClass().getSimpleName(), e.getMessage());
        }
        Seguida seguida = seguir(corrida);
        String motivo = motivoDelFallo(corrida);
        return "Se lanza la corrida %d y termina `%s` en %s s%s"
                .formatted(
                        corrida,
                        seguida.estado(),
                        centesimas(seguida.milisegundos()),
                        seguida.estado().equals(COMPLETADA)
                                ? "; cuadra: " + (cuadra(corrida) ? "sí" : "**no**") + "; conteos " + conteos(corrida)
                                : motivo.isEmpty() ? "" : ": " + motivo);
    }

    private static String comparar(Map<String, Long> antes, Map<String, Long> despues, long vivos, long abiertos) {
        boolean igual = antes.equals(despues);
        boolean coherente = despues.get("cruces vivos") == vivos
                && despues.get("errores abiertos") == abiertos
                && despues.get("con cruce y con error") == 0;
        if (igual && coherente) {
            return "No: la base queda igual (%s cruces vivos, %s errores abiertos)"
                    .formatted(miles(vivos), miles(abiertos));
        }
        return (coherente ? "No, pero la base cambió" : "**Sí**") + ": antes " + antes + ", después " + despues;
    }

    private ResultadoRecepcion recibirOtraVez(String nombre, TipoInsumo tipo, byte[] contenido) {
        return ingesta.recibir(new EntradaArchivo(
                nombre,
                OrigenArchivo.CARGA_MANUAL,
                tipo,
                tipo.usaPackComun() ? null : EscenarioDeConciliacion.DINERS,
                usuarios.idDelSistema(),
                new ByteArrayInputStream(contenido)));
    }

    private static String describir(ResultadoRecepcion resultado, long original) {
        if (resultado instanceof ResultadoRecepcion.Duplicado duplicado) {
            return "`Duplicado`: remite al archivo %s%s, recibido el %s"
                    .formatted(
                            duplicado.originalId(),
                            duplicado.originalId() == original ? " (el original)" : " (**otro**)",
                            duplicado.recibidoAt());
        }
        return "`" + resultado + "`";
    }

    /** Parada: el fallo solo se provoca en el contenedor de esta campaña, con su imagen, creado por Testcontainers. */
    private static void comprobarElContenedor() {
        BaseDeDatosDePrueba.Contenedor contenedor = BaseDeDatosDePrueba.contenedor();
        assertThat(contenedor.id()).as("Parada: sin contenedor").isNotBlank();
        assertThat(contenedor.imagen()).as("Parada: otra imagen").isEqualTo(IMAGEN);
        assertThat(contenedor.deTestcontainers())
                .as("Parada: el contenedor no es de Testcontainers")
                .isTrue();
        assertThat(contenedor.nombre()).as("Parada: es la base local").doesNotContain(CONTENEDOR_LOCAL);
    }

    private long transaccionesConfirmadas() {
        return contar("SELECT xact_commit FROM pg_stat_database WHERE datname = current_database()");
    }

    private long contar(String consulta) {
        Long valor = jdbc.queryForObject(consulta, Long.class);
        return valor == null ? 0 : valor;
    }

    private static Informe informe(String escenario, String condiciones) {
        return new Informe(SALIDA, escenario, condiciones);
    }

    /** El texto de una sentencia en una celda: en una línea, sin barras y abreviado. */
    private static String abreviar(String texto) {
        String linea = texto.replaceAll("\\s+", " ")
                .replace("|", "/")
                .replace("`", "'")
                .strip();
        return linea.length() <= TEXTO_DE_LA_SENTENCIA ? linea : linea.substring(0, TEXTO_DE_LA_SENTENCIA) + "…";
    }

    private static void dormir(Duration duracion) {
        try {
            Thread.sleep(duracion);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    // VOL-08: la tabla de laboratorio y las cuatro formas de insertar

    /** Una forma de insertar las filas en la tabla de laboratorio, en una transacción. */
    @FunctionalInterface
    private interface Insercion {
        void insertar(List<Object[]> filas) throws SQLException;
    }

    private static Connection conexionDuena(String url) throws SQLException {
        Map<String, String> propiedades = BaseDeDatosDePrueba.propiedades();
        return DriverManager.getConnection(
                url, propiedades.get("spring.flyway.user"), propiedades.get("spring.flyway.password"));
    }

    private static void crearLaTablaDeLaboratorio(Connection conexion) throws SQLException {
        try (Statement orden = conexion.createStatement()) {
            orden.execute("CREATE TABLE " + TABLA_DE_LABORATORIO + " ("
                    + "id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY, archivo_id BIGINT NOT NULL,"
                    + " nro_linea INTEGER NOT NULL, lote TEXT, autorizacion TEXT, voucher TEXT, fecha DATE,"
                    + " valor NUMERIC(14,2) NOT NULL, asiento_erp TEXT, perfil_contable TEXT,"
                    + " valores_originales JSONB NOT NULL, identidad_hash TEXT NOT NULL)");
        }
    }

    /** Vacía la tabla fuera de la medición y mide una inserción, con su confirmación. */
    private static Medida insertar(Connection vaciar, Insercion forma, List<Object[]> filas) {
        try (Statement orden = vaciar.createStatement()) {
            orden.execute("TRUNCATE " + TABLA_DE_LABORATORIO);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
        return medir("inserción de " + filas.size(), () -> {
                    try {
                        forma.insertar(filas);
                        return filas.size();
                    } catch (SQLException e) {
                        throw new IllegalStateException(e);
                    }
                })
                .medida();
    }

    /** (a) {@code JdbcTemplate.update} en un bucle, en una transacción. */
    private static void unaPorFila(Connection conexion, List<Object[]> filas) throws SQLException {
        enUnaTransaccion(conexion, plantilla -> filas.forEach(fila -> plantilla.update(INSERTAR, fila)));
    }

    /** (b) y (c) {@code JdbcTemplate.batchUpdate} de 1.000 en 1.000, en una transacción. */
    private static void enLotes(Connection conexion, List<Object[]> filas) throws SQLException {
        enUnaTransaccion(
                conexion,
                plantilla -> plantilla.batchUpdate(INSERTAR, filas, LOTE_JDBC, (orden, fila) -> {
                    for (int i = 0; i < fila.length; i++) {
                        orden.setObject(i + 1, fila[i]);
                    }
                }));
    }

    /** (d) {@code COPY} con el {@code CopyManager} de pgjdbc, en una transacción; el CSV se arma dentro de la medida. */
    private static void copiar(Connection conexion, List<Object[]> filas) throws SQLException {
        StringBuilder csv = new StringBuilder();
        for (Object[] fila : filas) {
            for (int i = 0; i < fila.length; i++) {
                if (i > 0) {
                    csv.append(',');
                }
                csv.append('"').append(fila[i].toString().replace("\"", "\"\"")).append('"');
            }
            csv.append('\n');
        }
        conexion.setAutoCommit(false);
        try {
            conexion.unwrap(PGConnection.class)
                    .getCopyAPI()
                    .copyIn(
                            "COPY " + TABLA_DE_LABORATORIO + " (" + COLUMNAS + ") FROM STDIN (FORMAT csv)",
                            new StringReader(csv.toString()));
            conexion.commit();
        } catch (IOException e) {
            conexion.rollback();
            throw new UncheckedIOException(e);
        } finally {
            conexion.setAutoCommit(true);
        }
    }

    @FunctionalInterface
    private interface ConPlantilla {
        void usar(JdbcTemplate plantilla);
    }

    private static void enUnaTransaccion(Connection conexion, ConPlantilla accion) throws SQLException {
        conexion.setAutoCommit(false);
        try {
            accion.usar(new JdbcTemplate(new SingleConnectionDataSource(conexion, true)));
            conexion.commit();
        } catch (RuntimeException e) {
            conexion.rollback();
            throw e;
        } finally {
            conexion.setAutoCommit(true);
        }
    }

    /** Filas inventadas con la forma de una cuenta por cobrar; la misma semilla da las mismas filas. */
    private static List<Object[]> filasDeLaboratorio(int cuantas, long semilla) {
        Random azar = new Random(semilla);
        HexFormat hex = HexFormat.of();
        LocalDate fecha = LocalDate.of(2026, 11, 3);
        List<Object[]> filas = new ArrayList<>(cuantas);
        for (int i = 0; i < cuantas; i++) {
            String lote = Integer.toString(200_000 + i / 1_000);
            String voucher = Integer.toString(100_000 + i);
            String autorizacion = Integer.toString(100_000 + azar.nextInt(900_000));
            BigDecimal valor = BigDecimal.valueOf(500 + azar.nextInt(49_501), 2);
            byte[] huella = new byte[32];
            azar.nextBytes(huella);
            filas.add(new Object[] {
                1L,
                i + 1,
                lote,
                autorizacion,
                voucher,
                fecha.plusDays(i % 7),
                valor,
                "AS-" + (900_000 + i),
                "DINERS",
                "{\"lote\": \"%s\", \"voucher\": \"%s\", \"autorizacion\": \"%s\", \"valor\": \"%s\"}"
                        .formatted(lote, voucher, autorizacion, valor),
                hex.formatHex(huella)
            });
        }
        return filas;
    }
}
