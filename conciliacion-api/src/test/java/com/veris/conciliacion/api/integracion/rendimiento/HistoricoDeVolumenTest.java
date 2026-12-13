package com.veris.conciliacion.api.integracion.rendimiento;

import static com.veris.conciliacion.api.integracion.rendimiento.CampanaDeVolumen.centesimas;
import static com.veris.conciliacion.api.integracion.rendimiento.CampanaDeVolumen.comprobarElEquipo;
import static com.veris.conciliacion.api.integracion.rendimiento.CampanaDeVolumen.miles;
import static org.assertj.core.api.Assertions.assertThat;

import com.veris.conciliacion.api.integracion.BaseDeDatosDePrueba;
import com.veris.conciliacion.api.integracion.ConfiguracionDePrueba;
import com.veris.conciliacion.api.integracion.corrida.EscenarioDeConciliacion;
import com.veris.conciliacion.api.integracion.ingesta.ArchivosSinteticos;
import com.veris.conciliacion.api.integracion.rendimiento.CampanaDeVolumen.Informe;
import com.veris.conciliacion.api.sinteticos.VolumenSintetico;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaService;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaService;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import com.veris.conciliacion.batch.persistencia.auditoria.AuditoriaRepository;
import com.veris.conciliacion.batch.persistencia.cruce.CrucePropuestoRepository;
import com.veris.conciliacion.batch.persistencia.errores.ErrorConciliacionRepository;
import com.veris.conciliacion.batch.persistencia.errores.SobranteRepository;
import com.veris.conciliacion.batch.persistencia.historico.HistoricoRepository;
import com.veris.conciliacion.batch.persistencia.ingesta.PartidaAbiertaErpRepository;
import com.veris.conciliacion.batch.persistencia.voucher.VoucherRepository;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.IntSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Campañas 3 y 5 del PROMPT 22.2 (AP-346): el crecimiento del histórico (VOL-11 a VOL-13) y la base con millones de vales
 * (VOL-20 y VOL-21), según {@code 15-ANALISIS-CRECIMIENTO-BASE-DATOS.md} §3 y §4 y
 * {@code 16-INFORME-ESCALABILIDAD-BASE-DATOS.md} §3.2. Deja sus cifras en {@code target/campana-3/} y
 * {@code target/campana-5/}, con los planes completos.
 *
 * <p>La aplicación concilia un corte sintético, el patrón, y el script {@code rendimiento/historico-sintetico.sql} lo
 * copia hacia atrás en el tiempo dentro del contenedor, hasta cada horizonte o cada tamaño. En cada uno se miden los
 * tamaños y las consultas de 15 §4: su SQL es el de la aplicación, que se lee del registro del contenedor al llamar a
 * los repositorios, y se repite con {@code EXPLAIN (ANALYZE, BUFFERS, SETTINGS)} con plan específico y genérico.
 *
 * <p>No corre con {@code mvn verify}: se pide con {@code -Drendimiento=true}, una serie por ejecución de Maven, para que
 * cada una use un contenedor nuevo: {@code campana.ritmo} (vales al mes), {@code campana.reporte} (SEMANAL o DIARIO),
 * {@code campana.horizontes}, {@code campana.vol12} (horizontes con VOL-12), {@code campana.vol12.minutos} y
 * {@code campana.bases} (VOL-20 y VOL-21). Datos sintéticos.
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
@DisplayName("Campañas 3 y 5: histórico y escalabilidad de la base (PROMPT 22.2; VOL-11 a VOL-13, VOL-20 y VOL-21)")
class HistoricoDeVolumenTest {

    private static final Logger LOG = LoggerFactory.getLogger(HistoricoDeVolumenTest.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static final int RITMO = Integer.getInteger("campana.ritmo", 190_000);
    private static final String REPORTE = System.getProperty("campana.reporte", "SEMANAL");
    private static final int VALES = Integer.getInteger("campana.vales", 24_000);

    /** Las partidas de una carga del reporte (15 §2.2). */
    private static final int PARTIDAS = Integer.getInteger("campana.partidas", 45_290);

    private static final List<Integer> HORIZONTES = lista("campana.horizontes", "1,7,30,90,180,365");
    private static final List<Integer> CON_VOL12 = lista("campana.vol12", "30,90,365");
    private static final List<Integer> MINUTOS_VOL12 = lista("campana.vol12.minutos", "5,30");
    private static final List<Integer> BASES = lista("campana.bases", "500000,1000000,5000000,10000000");

    /** Días de un mes y cargas por mes de cada frecuencia, como en 15 §2.2. */
    private static final BigDecimal DIAS_DEL_MES = BigDecimal.valueOf(30);

    private static final BigDecimal SEMANAS_DEL_MES = new BigDecimal("4.2857");
    private static final BigDecimal DIAS_HABILES_DEL_MES = BigDecimal.valueOf(22);

    private static final Duration ESPERA_DE_LA_CORRIDA = Duration.ofMinutes(20);
    private static final String SCRIPT = "/rendimiento/historico-sintetico.sql";
    private static final String MARCA = "marca-historico:";
    private static final int PAGINA = 50;
    private static final int EJECUCIONES = 3;
    private static final String ABIERTO = "estado NOT IN ('RESUELTO_MATCH','RESUELTO_SOBRANTE','DESCARTADO')";
    private static final List<String> TABLAS = List.of(
            "transacciones_canonicas",
            "partidas_abiertas_erp",
            "matches",
            "errores_conciliacion",
            "calculos",
            "auditoria",
            "archivos_ingestados",
            "liquidaciones",
            "corridas");
    private static final List<String> TABLAS_VOL12 =
            List.of("partidas_abiertas_erp", "transacciones_canonicas", "matches", "errores_conciliacion");

    @DynamicPropertySource
    static void baseDeDatos(DynamicPropertyRegistry registro) {
        BaseDeDatosDePrueba.registrar(registro);
        // El bloque de .env.example: la configuración no tiene valor por omisión
        registro.add("conciliacion.corrida.bloque", () -> 1000);
    }

    @Autowired
    private IngestaService ingesta;

    @Autowired
    private CorridaService corridas;

    @Autowired
    private UsuarioQueryService usuarios;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private CrucePropuestoRepository crucesPropuestos;

    @Autowired
    private ErrorConciliacionRepository errores;

    @Autowired
    private AuditoriaRepository auditoria;

    @Autowired
    private SobranteRepository sobrantes;

    @Autowired
    private HistoricoRepository historico;

    @Autowired
    private VoucherRepository vouchers;

    @Autowired
    private PartidaAbiertaErpRepository partidas;

    private EscenarioDeConciliacion escenarios;

    /** El corte que se copia, con su carga y lo que tiene; y los cortes que hizo la aplicación, que no son copias. */
    private record Patron(long corte, long carga, long vales, long vivos, long abiertos, LocalDate hasta) {}

    /** Una sentencia de la aplicación, leída del registro, con sus parámetros como texto ({@code null} si no tiene). */
    private record Sentencia(String sql, List<String> parametros) {}

    /** Lo que se anota de un plan: tiempos, buffers, recorridos, filas descartadas y particiones. */
    private record Plan(
            long planificacionUs,
            long ejecucionUs,
            long leidos,
            long enMemoria,
            String recorridos,
            long descartadas,
            int particiones,
            String json) {}

    private final Set<Long> cortesDeLaAplicacion = new LinkedHashSet<>();
    private int copias;

    @BeforeEach
    void comprobarQueEsLaBaseDelContenedor() {
        CampanaDeVolumen.comprobarQueEsLaBaseDelContenedor(jdbc);
        escenarios = new EscenarioDeConciliacion(ingesta, corridas, usuarios, jdbc);
    }

    // VOL-11 a VOL-13

    @Test
    @DisplayName("VOL-11 a VOL-13 El histórico por días: tamaños, autovacuum y consultas en cada horizonte")
    void vol11a13Historico() throws IOException, SQLException, InterruptedException {
        String serie = "%dk-%s".formatted(RITMO / 1_000, REPORTE.toLowerCase(Locale.ROOT));
        Path salida = Path.of("target", "campana-3");
        comprobarElEquipo(salida);
        BigDecimal paso = paso();
        int sinVale = sinValePorCopia(REPORTE.equals("DIARIO") ? DIAS_HABILES_DEL_MES : SEMANAS_DEL_MES);
        String condiciones = ("Serie %s: %s vales al mes, reporte %s. Patrón: %s vales, %s con partida, carga de %s"
                        + " partidas. Una copia cada %s días, con %s partidas sin vale.")
                .formatted(
                        serie,
                        miles(RITMO),
                        REPORTE.toLowerCase(Locale.ROOT),
                        miles(VALES),
                        miles(VALES * 2L / 3),
                        miles(PARTIDAS),
                        paso.toPlainString().replace('.', ','),
                        miles(sinVale));
        Informe tamanos = new Informe(salida, "VOL-11-" + serie, condiciones);
        Informe consultas = new Informe(salida, "VOL-13-" + serie, condiciones);
        Informe vacio = new Informe(salida, "VOL-12-" + serie, condiciones);
        cabeceraDeTamanos(tamanos, "Días");
        cabeceraDeConsultas(consultas, "Días");
        vacio.cabecera(
                "Días",
                "Tabla",
                "Momento",
                "Vivas",
                "Muertas",
                "Modificadas desde ANALYZE",
                "Último autovacuum",
                "Último autoanalyze",
                "Autovacuums",
                "VACUUM (ANALYZE) manual");
        try (Connection admin = administracion()) {
            Patron patron = patron();
            for (int dias : HORIZONTES) {
                comprobarElEquipo(salida);
                long valesDelHorizonte = BigDecimal.valueOf(RITMO)
                        .multiply(BigDecimal.valueOf(dias))
                        .divide(DIAS_DEL_MES, 0, RoundingMode.CEILING)
                        .longValue();
                int hasta = Math.toIntExact(Math.max(0, ceil(valesDelHorizonte, VALES) - 1));
                long ms = copiar(admin, patron, hasta, paso, sinVale);
                comprobarLasCopias(patron);
                filaDeTamanos(tamanos, Integer.toString(dias), admin, ms);
                medirConsultas(consultas, Integer.toString(dias), admin, patron, salida, serie + "-" + dias);
                if (CON_VOL12.contains(dias)) {
                    vol12(vacio, dias, admin);
                }
                tamanos.escribir();
                consultas.escribir();
                vacio.escribir();
            }
            notas(tamanos, consultas);
            vacio.nota(
                    "Tras cada momento, lo de `pg_stat_user_tables`, sumado por tabla (las particiones con su tabla)."
                            + " La carga es un reporte nuevo de " + miles(PARTIDAS)
                            + " partidas, que retira la vigente, y la"
                            + " corrida concilia un corte nuevo de " + miles(VALES)
                            + " vales. Configuración de autovacuum por"
                            + " omisión, sin cambiarla. El `VACUUM (ANALYZE, VERBOSE)` manual va después de la última toma.");
        } finally {
            tamanos.escribir();
            consultas.escribir();
            vacio.escribir();
        }
    }

    // VOL-20 y VOL-21

    @Test
    @DisplayName("VOL-20 y VOL-21 La base con 0,5, 1, 5 y 10 millones de vales: tamaños, consultas, VACUUM y copia")
    void vol20y21Bases() throws IOException, SQLException, InterruptedException {
        Path salida = Path.of("target", "campana-5");
        comprobarElEquipo(salida);
        BigDecimal paso = paso();
        int sinVale = sinValePorCopia(SEMANAS_DEL_MES);
        String condiciones = ("Ritmo de %s vales al mes y reporte semanal: una copia cada %s días, con %s partidas sin"
                        + " vale. Patrón: %s vales, %s con partida, carga de %s partidas.")
                .formatted(
                        miles(RITMO),
                        paso.toPlainString().replace('.', ','),
                        miles(sinVale),
                        miles(VALES),
                        miles(VALES * 2L / 3),
                        miles(PARTIDAS));
        Informe tamanos = new Informe(salida, "VOL-20-21-tamanos", condiciones);
        Informe consultas = new Informe(salida, "VOL-20-21-consultas", condiciones);
        Informe mantenimiento = new Informe(salida, "VOL-20-21-mantenimiento", condiciones);
        cabeceraDeTamanos(tamanos, "Vales en la base");
        cabeceraDeConsultas(consultas, "Vales en la base");
        mantenimiento.cabecera(
                "Vales en la base",
                "ANALYZE de la base",
                "VACUUM (ANALYZE) de las 4 tablas",
                "Copia lógica (pg_dump -Fc)",
                "Tamaño de la copia");
        try (Connection admin = administracion()) {
            Patron patron = patron();
            for (int vales : BASES) {
                comprobarElEquipo(salida);
                int hasta = Math.toIntExact(Math.max(0, ceil(vales, VALES) - 1));
                long ms = copiar(admin, patron, hasta, paso, sinVale);
                comprobarLasCopias(patron);
                String etiqueta = miles(vales);
                filaDeTamanos(tamanos, etiqueta, admin, ms);
                medirConsultas(consultas, etiqueta, admin, patron, salida, "base-" + vales);
                String analyze = centesimas(cronometrar(() -> ejecutar(admin, "ANALYZE"))) + " s";
                String vacuum = centesimas(cronometrar(() -> TABLAS_VOL12.forEach(
                                tabla -> ejecutar(admin, "VACUUM (ANALYZE) conciliacion." + tabla))))
                        + " s";
                String[] copia = copiaLogica(admin);
                mantenimiento.fila(etiqueta, analyze, vacuum, copia[0], copia[1]);
                tamanos.escribir();
                consultas.escribir();
                mantenimiento.escribir();
            }
            notas(tamanos, consultas);
            mantenimiento.nota("La copia lógica se hace y se borra dentro del contenedor; es el tiempo de `pg_dump`.");
        } finally {
            tamanos.escribir();
            consultas.escribir();
            mantenimiento.escribir();
        }
    }

    // El patrón y las copias

    /** La aplicación concilia un corte sintético con su reporte: es lo que se copia. */
    private Patron patron() {
        LocalDate fecha = ArchivosSinteticos.nuevoCorte();
        int conPartida = VALES * 2 / 3;
        VolumenSintetico.Entrega entrega = VolumenSintetico.generar(
                Path.of(ConfiguracionDePrueba.RUTA_PACKS),
                fecha,
                ArchivosSinteticos.nuevaSemilla(),
                VALES,
                conPartida,
                PARTIDAS - conPartida);
        long corte = escenarios.corteDe(escenarios.recibirEntrega(entrega.zip()));
        long carga = escenarios.cargarReporte("reporte-patron.xlsx", entrega.reporteBc());
        long corrida = escenarios.conciliar(corte, ESPERA_DE_LA_CORRIDA);
        comprobarLaConciliacion(corrida, "el patrón");
        cortesDeLaAplicacion.add(corte);
        Map<String, Object> fila = jdbc.queryForMap(
                "SELECT (SELECT count(*) FROM transacciones_canonicas WHERE corte_id = ?) AS vales,"
                        + " (SELECT count(*) FROM matches m JOIN transacciones_canonicas t ON t.id = m.transaccion_id"
                        + "   WHERE t.corte_id = ? AND m.estado IN ('PROPUESTO','CONFIRMADO')) AS vivos,"
                        + " (SELECT count(*) FROM errores_conciliacion WHERE corte_id = ? AND " + ABIERTO
                        + ") AS abiertos",
                corte,
                corte,
                corte);
        LOG.info("MEDICION patrón: corte {}, carga {}, {}", corte, carga, fila);
        return new Patron(
                corte,
                carga,
                ((Number) fila.get("vales")).longValue(),
                ((Number) fila.get("vivos")).longValue(),
                ((Number) fila.get("abiertos")).longValue(),
                jdbc.queryForObject("SELECT fecha_hasta FROM cortes WHERE id = ?", LocalDate.class, corte));
    }

    private void comprobarLaConciliacion(long corrida, String que) {
        Boolean cuadra = jdbc.queryForObject(
                "SELECT estado = 'COMPLETADA' AND (resultados->>'cuadra_conteo')::boolean"
                        + " AND (resultados->>'cuadra_monto')::boolean FROM corridas WHERE id = ?",
                Boolean.class,
                corrida);
        assertThat(cuadra)
                .as("Parada: la ecuación de control no cuadra en " + que)
                .isTrue();
    }

    /** Instala el script y deja la sesión marcada: el script no corre en una sesión sin la marca. */
    private static Connection administracion() throws SQLException, IOException {
        Connection admin = BaseDeDatosDePrueba.conexionDeAdministracion();
        try (InputStream script = HistoricoDeVolumenTest.class.getResourceAsStream(SCRIPT);
                Statement orden = admin.createStatement()) {
            orden.execute(new String(script.readAllBytes(), StandardCharsets.UTF_8));
            orden.execute("SET laboratorio.contenedor = 'si'");
        }
        return admin;
    }

    /** Copia el patrón hasta la copia {@code hasta}, desde la siguiente a las que ya hay, y devuelve cuánto tardó. */
    private long copiar(Connection admin, Patron patron, int hasta, BigDecimal paso, int sinVale) {
        if (hasta <= copias) {
            return 0;
        }
        int desde = copias + 1;
        long ms = cronometrar(() -> ejecutar(
                admin,
                "CALL laboratorio.copiar_corte(%d, %d, %d, %s, %d)"
                        .formatted(patron.corte(), desde, hasta, paso.toPlainString(), sinVale)));
        LOG.info("MEDICION copias {} a {}: {} ms", desde, hasta, ms);
        // Estadísticas al día antes de comprobar las copias: con tablas recién crecidas, el planificador elige mal
        long analyze = cronometrar(() -> ejecutar(admin, "ANALYZE"));
        LOG.info("MEDICION ANALYZE tras copiar: {} ms", analyze);
        copias = hasta;
        return ms;
    }

    /** Parada: las copias tienen que tener lo mismo que el patrón. */
    private void comprobarLasCopias(Patron patron) {
        Long[] propios = cortesDeLaAplicacion.toArray(Long[]::new);
        Map<String, Object> fila = jdbc.queryForMap(
                "SELECT (SELECT count(*) FROM cortes WHERE NOT id = ANY(?)) AS cortes,"
                        + " (SELECT count(*) FROM transacciones_canonicas WHERE NOT corte_id = ANY(?)) AS vales,"
                        + " (SELECT count(*) FROM matches m JOIN transacciones_canonicas t ON t.id = m.transaccion_id"
                        + "   WHERE NOT t.corte_id = ANY(?) AND m.estado IN ('PROPUESTO','CONFIRMADO')) AS vivos,"
                        + " (SELECT count(*) FROM errores_conciliacion WHERE NOT corte_id = ANY(?) AND " + ABIERTO
                        + ") AS abiertos",
                propios,
                propios,
                propios,
                propios);
        assertThat(fila)
                .as("Parada: las copias no tienen lo del patrón")
                .containsEntry("cortes", (long) copias)
                .containsEntry("vales", copias * patron.vales())
                .containsEntry("vivos", copias * patron.vivos())
                .containsEntry("abiertos", copias * patron.abiertos());
    }

    /** Días entre una copia y la siguiente: lo que tarda el ritmo en juntar los vales del patrón. */
    private static BigDecimal paso() {
        assertThat(REPORTE).as("campana.reporte").isIn("SEMANAL", "DIARIO");
        BigDecimal paso = BigDecimal.valueOf(VALES)
                .multiply(DIAS_DEL_MES)
                .divide(BigDecimal.valueOf(RITMO), 4, RoundingMode.HALF_UP);
        assertThat(paso).as("Cada copia tiene que empezar otro día").isGreaterThanOrEqualTo(BigDecimal.ONE);
        return paso;
    }

    /**
     * Las partidas sin vale de cada copia para que las partidas al mes sean las de 15 §2.2: las cargas del mes por las
     * partidas de una carga, repartidas entre las copias del mes, menos las que tienen cruce. Nunca menos de cero.
     */
    private static int sinValePorCopia(BigDecimal cargasDelMes) {
        BigDecimal copiasDelMes = BigDecimal.valueOf(RITMO).divide(BigDecimal.valueOf(VALES), 6, RoundingMode.HALF_UP);
        BigDecimal porCopia =
                cargasDelMes.multiply(BigDecimal.valueOf(PARTIDAS)).divide(copiasDelMes, 0, RoundingMode.HALF_UP);
        return Math.max(0, porCopia.intValue() - VALES * 2 / 3);
    }

    // VOL-11: tamaños

    private static void cabeceraDeTamanos(Informe informe, String primera) {
        informe.cabecera(
                primera,
                "Copias (tiempo de copiar)",
                "Vales",
                "Partidas",
                "Cruces",
                "Errores",
                "Cálculos",
                "Auditoría",
                "Archivos",
                "Particiones de vales",
                "Base entera");
    }

    private void filaDeTamanos(Informe informe, String etiqueta, Connection admin, long msDeCopiar) {
        ejecutar(admin, "ANALYZE");
        Map<String, String> celdas = new LinkedHashMap<>();
        int particiones = 0;
        for (String tabla : TABLAS) {
            Map<String, Object> fila = jdbc.queryForMap(
                    "SELECT sum(greatest(c.reltuples, 0))::bigint AS filas,"
                            + " sum(pg_total_relation_size(c.oid))::bigint AS total,"
                            + " sum(pg_indexes_size(c.oid))::bigint AS indices, count(*) AS partes"
                            // Una tabla sin particiones no sale en pg_partition_tree: se mide ella misma
                            + " FROM pg_class c WHERE c.oid IN (SELECT relid FROM pg_partition_tree(?::regclass) WHERE isleaf)"
                            + " OR (c.oid = ?::regclass AND c.relkind = 'r')",
                    "conciliacion." + tabla,
                    "conciliacion." + tabla);
            celdas.put(
                    tabla,
                    "%s filas · %s (índices %s)"
                            .formatted(
                                    miles(((Number) fila.get("filas")).longValue()),
                                    tamano(((Number) fila.get("total")).longValue()),
                                    tamano(((Number) fila.get("indices")).longValue())));
            if (tabla.equals("transacciones_canonicas")) {
                particiones = ((Number) fila.get("partes")).intValue();
            }
        }
        Long base = jdbc.queryForObject("SELECT pg_database_size(current_database())", Long.class);
        informe.fila(
                etiqueta,
                "%d (%s s)".formatted(copias, centesimas(msDeCopiar)),
                celdas.get("transacciones_canonicas"),
                celdas.get("partidas_abiertas_erp"),
                celdas.get("matches"),
                celdas.get("errores_conciliacion"),
                celdas.get("calculos"),
                celdas.get("auditoria"),
                celdas.get("archivos_ingestados"),
                Integer.toString(particiones),
                tamano(base == null ? 0 : base));
    }

    // VOL-12: autovacuum y filas muertas

    private void vol12(Informe informe, int dias, Connection admin) throws InterruptedException {
        String etiqueta = Integer.toString(dias);
        tomar(informe, etiqueta, "antes");
        LocalDate fecha = ArchivosSinteticos.nuevoCorte();
        int conPartida = VALES * 2 / 3;
        VolumenSintetico.Entrega entrega = VolumenSintetico.generar(
                Path.of(ConfiguracionDePrueba.RUTA_PACKS),
                fecha,
                ArchivosSinteticos.nuevaSemilla(),
                VALES,
                conPartida,
                PARTIDAS - conPartida);
        long corte = escenarios.corteDe(escenarios.recibirEntrega(entrega.zip()));
        cortesDeLaAplicacion.add(corte);
        long carga =
                cronometrar(() -> escenarios.cargarReporte("reporte-vol12-" + dias + ".xlsx", entrega.reporteBc()));
        long[] corrida = new long[1];
        long conciliacion = cronometrar(() -> corrida[0] = escenarios.conciliar(corte, ESPERA_DE_LA_CORRIDA));
        comprobarLaConciliacion(corrida[0], "la corrida de VOL-12");
        Instant despues = Instant.now();
        tomar(
                informe,
                etiqueta,
                "justo después (carga %s s, corrida %s s)".formatted(centesimas(carga), centesimas(conciliacion)));
        for (int minutos : MINUTOS_VOL12) {
            Duration falta = Duration.between(Instant.now(), despues.plus(Duration.ofMinutes(minutos)));
            if (!falta.isNegative()) {
                Thread.sleep(falta);
            }
            tomar(informe, etiqueta, "a los " + minutos + " min");
        }
        for (String tabla : TABLAS_VOL12) {
            long ms = cronometrar(() -> ejecutar(admin, "VACUUM (ANALYZE, VERBOSE) conciliacion." + tabla));
            informe.fila(etiqueta, tabla, "VACUUM manual", "", "", "", "", "", "", centesimas(ms) + " s");
        }
    }

    private void tomar(Informe informe, String dias, String momento) {
        jdbc.query(
                "SELECT coalesce(pp.relname, s.relname) AS tabla, sum(s.n_live_tup) AS vivas,"
                        + " sum(s.n_dead_tup) AS muertas, sum(s.n_mod_since_analyze) AS modificadas,"
                        + " max(s.last_autovacuum) AS autovacuum, max(s.last_autoanalyze) AS autoanalyze,"
                        + " sum(s.autovacuum_count) AS autovacuums"
                        + " FROM pg_stat_user_tables s LEFT JOIN pg_inherits i ON i.inhrelid = s.relid"
                        + " LEFT JOIN pg_class pp ON pp.oid = i.inhparent"
                        + " WHERE s.schemaname = 'conciliacion' AND coalesce(pp.relname, s.relname) = ANY(?)"
                        + " GROUP BY 1 ORDER BY 1",
                (ResultSet fila) -> {
                    informe.fila(
                            dias,
                            fila.getString("tabla"),
                            momento,
                            miles(fila.getLong("vivas")),
                            miles(fila.getLong("muertas")),
                            miles(fila.getLong("modificadas")),
                            Optional.ofNullable(fila.getString("autovacuum")).orElse("—"),
                            Optional.ofNullable(fila.getString("autoanalyze")).orElse("—"),
                            Long.toString(fila.getLong("autovacuums")),
                            "");
                },
                (Object) TABLAS_VOL12.toArray(String[]::new));
    }

    // VOL-13: consultas

    private static void cabeceraDeConsultas(Informe informe, String primera) {
        informe.cabecera(
                primera,
                "Consulta",
                "Filas",
                "Específico: planificación / ejecución",
                "Genérico: planificación / ejecución",
                "Buffers (memoria / disco)",
                "Recorridos",
                "Filas descartadas",
                "Particiones de vales");
    }

    /** Las consultas de 15 §4, como las llama la aplicación, con el corte del patrón y el mes que termina en él. */
    private Map<String, IntSupplier> consultas(Patron patron) {
        long corte = patron.corte();
        // Auditoría, sobrantes e histórico filtran por la fecha de registro, no por la del corte: el último mes hasta
        // hoy
        LocalDate hasta = LocalDate.now(ZoneId.of("America/Guayaquil"));
        LocalDate desde = hasta.minusDays(30);
        List<Long> cruces = jdbc.queryForList(
                "SELECT m.id FROM matches m JOIN transacciones_canonicas t ON t.id = m.transaccion_id"
                        + " WHERE t.corte_id = ? ORDER BY m.id LIMIT ?",
                Long.class,
                corte,
                PAGINA);
        Long vigente =
                jdbc.queryForObject("SELECT max(archivo_id) FROM partidas_abiertas_erp WHERE vigente", Long.class);
        Map<String, IntSupplier> consultas = new LinkedHashMap<>();
        consultas.put(
                "1 Cruces por confirmar, una página",
                () -> crucesPropuestos.pagina(corte, "PROPUESTO", PAGINA, 0).size());
        consultas.put(
                "2 Otras cuentas del lote y voucher",
                () -> crucesPropuestos.otrasDelLoteYVoucher(cruces, 10).size());
        consultas.put(
                "3a Bandeja de errores, una página",
                () -> errores.pagina(corte, null, null, 0, PAGINA).size());
        consultas.put("3b Bandeja de errores, su cuenta", () -> (int) errores.contar(corte, null, null));
        AuditoriaRepository.Filtros delMes = new AuditoriaRepository.Filtros(desde, hasta, null, null, List.of());
        consultas.put(
                "4a Auditoría de un mes, una página",
                () -> auditoria.pagina(delMes, false, 0, PAGINA).size());
        consultas.put("4b Auditoría de un mes, su cuenta", () -> (int) auditoria.contar(delMes));
        consultas.put(
                "5a Sobrantes de un mes",
                () -> sobrantes
                        .pagina(
                                new SobranteRepository.Filtros(null, null, null, null, desde, hasta),
                                SobranteRepository.Orden.FECHA_DESC,
                                0,
                                PAGINA)
                        .size());
        consultas.put(
                "5b Histórico de un mes",
                () -> historico
                        .pagina(new HistoricoRepository.Filtros(null, desde, hasta, null, null, null), false, 0, PAGINA)
                        .size());
        consultas.put(
                "6 Vales de un corte por estado",
                () -> vouchers.deCorteYEstado(corte, "CONCILIADA").size());
        consultas.put(
                "7 Partidas de la carga vigente",
                () -> partidas.deLaCarga(vigente == null ? 0 : vigente).size());
        return consultas;
    }

    /**
     * Llama a cada consulta mientras el contenedor registra las sentencias, lee la suya del registro y la repite con
     * {@code EXPLAIN} con plan específico y genérico, tres veces cada uno: se anota la tercera.
     */
    private void medirConsultas(
            Informe informe, String etiqueta, Connection admin, Patron patron, Path salida, String archivo)
            throws IOException {
        Map<String, IntSupplier> consultas = consultas(patron);
        String sesion = UUID.randomUUID().toString();
        Map<String, Integer> filas = new LinkedHashMap<>();
        ejecutar(admin, "ALTER SYSTEM SET log_min_duration_statement = 0");
        ejecutar(admin, "SELECT pg_reload_conf()");
        try {
            dormir(Duration.ofMillis(500));
            for (Map.Entry<String, IntSupplier> consulta : consultas.entrySet()) {
                ejecutar(
                        admin,
                        "SELECT '" + MARCA + sesion + ":" + consulta.getKey().split(" ")[0] + "'");
                filas.put(consulta.getKey(), consulta.getValue().getAsInt());
            }
            ejecutar(admin, "SELECT '" + MARCA + sesion + ":fin'");
        } finally {
            ejecutar(admin, "ALTER SYSTEM RESET log_min_duration_statement");
            ejecutar(admin, "SELECT pg_reload_conf()");
        }
        Map<String, Sentencia> sentencias = leerDelRegistro(BaseDeDatosDePrueba.registros(), sesion);
        Path planes = salida.resolve("planes");
        Files.createDirectories(planes);
        for (String consulta : consultas.keySet()) {
            String clave = consulta.split(" ")[0];
            Sentencia sentencia = sentencias.get(clave);
            if (sentencia == null) {
                informe.fila(
                        etiqueta,
                        consulta,
                        Integer.toString(filas.get(consulta)),
                        "no se leyó del registro",
                        "",
                        "",
                        "",
                        "",
                        "");
                continue;
            }
            try {
                Plan especifico = explicar(admin, sentencia, "force_custom_plan");
                Plan generico = explicar(admin, sentencia, "force_generic_plan");
                Files.writeString(planes.resolve(archivo + "-" + clave + "-especifico.json"), especifico.json());
                Files.writeString(planes.resolve(archivo + "-" + clave + "-generico.json"), generico.json());
                informe.fila(
                        etiqueta,
                        consulta,
                        miles(filas.get(consulta)),
                        ms(especifico.planificacionUs()) + " / " + ms(especifico.ejecucionUs()) + " ms",
                        ms(generico.planificacionUs()) + " / " + ms(generico.ejecucionUs()) + " ms",
                        miles(especifico.enMemoria()) + " / " + miles(especifico.leidos()),
                        especifico.recorridos(),
                        miles(especifico.descartadas()),
                        Integer.toString(especifico.particiones()));
            } catch (SQLException e) {
                LOG.warn("MEDICION no se pudo explicar la consulta {}", clave, e);
                informe.fila(
                        etiqueta,
                        consulta,
                        miles(filas.get(consulta)),
                        "no se pudo explicar: SQLState " + e.getSQLState(),
                        "",
                        "",
                        "",
                        "",
                        "");
                reponer(admin);
            }
        }
    }

    /** Las sentencias de la aplicación entre las marcas de esta sesión, por la clave de su consulta. */
    private static Map<String, Sentencia> leerDelRegistro(String registro, String sesion) {
        Pattern cabecera = Pattern.compile("^\\d{4}-\\d{2}-\\d{2} [\\d:.]+ \\S+ \\[(\\d+)\\] ([A-Z]+):  (.*)$");
        Pattern ejecucion =
                Pattern.compile("^duration: [\\d.]+ ms  (?:execute [^:]+|statement): (.*)$", Pattern.DOTALL);
        List<String[]> registros = new ArrayList<>();
        for (String linea : registro.split("\n", -1)) {
            Matcher m = cabecera.matcher(linea);
            if (m.matches()) {
                registros.add(new String[] {m.group(1), m.group(2), m.group(3)});
            } else if (!registros.isEmpty()) {
                String[] ultimo = registros.getLast();
                ultimo[2] = ultimo[2] + "\n" + linea;
            }
        }
        Map<String, Sentencia> sentencias = new LinkedHashMap<>();
        String clave = null;
        String pidDeLaMarca = null;
        for (int i = 0; i < registros.size(); i++) {
            String[] r = registros.get(i);
            if (!r[1].equals("LOG")) {
                continue;
            }
            Matcher m = ejecucion.matcher(r[2]);
            if (!m.matches()) {
                continue;
            }
            String sql = m.group(1).strip();
            int marca = sql.indexOf(MARCA + sesion + ":");
            if (marca >= 0) {
                clave = sql.substring(marca + (MARCA + sesion + ":").length()).replaceAll("'.*$", "");
                pidDeLaMarca = r[0];
                continue;
            }
            if (clave == null
                    || clave.equals("fin")
                    || r[0].equals(pidDeLaMarca)
                    || sql.isEmpty()
                    || sentencias.containsKey(clave)) {
                continue;
            }
            List<String> parametros = List.of();
            if (i + 1 < registros.size()
                    && registros.get(i + 1)[0].equals(r[0])
                    && registros.get(i + 1)[1].equals("DETAIL")
                    && registros.get(i + 1)[2].startsWith("Parameters: ")) {
                parametros = parametros(registros.get(i + 1)[2]);
            }
            sentencias.put(clave, new Sentencia(sql, parametros));
        }
        return sentencias;
    }

    private static List<String> parametros(String detalle) {
        Matcher m = Pattern.compile("\\$(\\d+) = (NULL|'((?:[^']|'')*)')").matcher(detalle);
        Map<Integer, String> porNumero = new TreeMap<>();
        while (m.find()) {
            porNumero.put(
                    Integer.parseInt(m.group(1)),
                    m.group(2).equals("NULL") ? null : m.group(3).replace("''", "'"));
        }
        return new ArrayList<>(porNumero.values());
    }

    /** La sentencia con EXPLAIN, como el rol de la aplicación y en su esquema, con el modo de plan pedido. */
    private static Plan explicar(Connection admin, Sentencia sentencia, String modo) throws SQLException {
        try (Statement orden = admin.createStatement()) {
            orden.execute("SET ROLE " + BaseDeDatosDePrueba.ROL_APLICACION);
            orden.execute("SET search_path = conciliacion");
            orden.execute("SET plan_cache_mode = " + modo);
            orden.execute("PREPARE consulta_historico AS " + sentencia.sql());
            try {
                String ejecutar = sentencia.parametros().isEmpty()
                        ? "EXECUTE consulta_historico"
                        : "EXECUTE consulta_historico("
                                + sentencia.parametros().stream()
                                        .map(p -> p == null ? "NULL" : "'" + p.replace("'", "''") + "'")
                                        .collect(Collectors.joining(", "))
                                + ")";
                String json = null;
                for (int i = 0; i < EJECUCIONES; i++) {
                    try (ResultSet fila =
                            orden.executeQuery("EXPLAIN (ANALYZE, BUFFERS, SETTINGS, FORMAT JSON) " + ejecutar)) {
                        fila.next();
                        json = fila.getString(1);
                    }
                }
                return plan(json);
            } finally {
                orden.execute("DEALLOCATE consulta_historico");
                orden.execute("RESET plan_cache_mode");
                orden.execute("RESET search_path");
                orden.execute("RESET ROLE");
            }
        }
    }

    private static void reponer(Connection admin) {
        try (Statement orden = admin.createStatement()) {
            orden.execute("DEALLOCATE ALL");
            orden.execute("RESET ALL");
            orden.execute("RESET ROLE");
            orden.execute("SET laboratorio.contenedor = 'si'");
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Plan plan(String json) {
        JsonNode raiz = JSON.readTree(json).get(0);
        JsonNode nodo = raiz.get("Plan");
        Set<String> recorridos = new TreeSet<>();
        Set<String> particiones = new TreeSet<>();
        long[] descartadas = new long[1];
        recorrer(nodo, recorridos, particiones, descartadas);
        return new Plan(
                Math.round(raiz.path("Planning Time").asDouble() * 1000),
                Math.round(raiz.path("Execution Time").asDouble() * 1000),
                nodo.path("Shared Read Blocks").asLong(),
                nodo.path("Shared Hit Blocks").asLong(),
                String.join("; ", recorridos),
                descartadas[0],
                particiones.size(),
                json);
    }

    private static void recorrer(JsonNode nodo, Set<String> recorridos, Set<String> particiones, long[] descartadas) {
        String tipo = nodo.path("Node Type").asString("");
        String relacion = nodo.path("Relation Name").asString("");
        if (!relacion.isEmpty()) {
            String indice = nodo.path("Index Name").asString("");
            String tabla = relacion.replaceAll("_\\d{6}$", "");
            recorridos.add(
                    tipo + " " + tabla + (indice.isEmpty() ? "" : " (" + indice.replaceAll("_\\d{6}_", "_") + ")"));
            if (relacion.matches("transacciones_canonicas_\\d{6}")) {
                particiones.add(relacion);
            }
        }
        descartadas[0] += nodo.path("Rows Removed by Filter").asLong()
                * Math.max(1, nodo.path("Actual Loops").asLong());
        for (JsonNode hijo : nodo.path("Plans")) {
            recorrer(hijo, recorridos, particiones, descartadas);
        }
    }

    private static void notas(Informe tamanos, Informe consultas) {
        tamanos.nota("Filas: `reltuples` tras `ANALYZE`, sumadas sobre las particiones. Tamaño: tabla con índices y"
                + " TOAST (`pg_total_relation_size`), y entre paréntesis sus índices. Las copias son del script"
                + " `historico-sintetico.sql` (AP-346): ids, fechas y huellas nuevas; partidas no vigentes.");
        consultas.nota("SQL de la aplicación, leído del registro del contenedor al llamar al repositorio, y repetido"
                + " como el rol de la aplicación con `EXPLAIN (ANALYZE, BUFFERS, SETTINGS)`: tres veces con cada modo"
                + " de plan, y se anota la tercera. Buffers, recorridos, filas descartadas y particiones son los del"
                + " plan específico; los planes completos están en `planes/`. Las consultas 1, 2, 3, 6 y 7 usan el corte"
                + " del patrón; la 4 y la 5, los 30 días hasta hoy por su fecha de registro, que en las copias va"
                + " hacia atrás. El patrón no tiene sobrantes: los declara una persona. La consulta 2 se pide con los 50 primeros cruces del corte, que son exactos: el patrón no tiene"
                + " cruces por confirmar. La 8 (cruce bancario vivo) no se mide: el histórico no tiene estados de"
                + " cuenta.");
    }

    // Campaña 5: la copia lógica

    private static String[] copiaLogica(Connection admin) throws IOException, InterruptedException {
        String archivo = "/tmp/copia-campana5.dump";
        Instant inicio = Instant.now();
        int salida = BaseDeDatosDePrueba.ejecutarEnElContenedor(
                "pg_dump", "-U", BaseDeDatosDePrueba.administrador(), "-d", "conciliacion", "-Fc", "-f", archivo);
        long ms = Duration.between(inicio, Instant.now()).toMillis();
        String tamano = "—";
        try (Statement orden = admin.createStatement();
                ResultSet fila = orden.executeQuery("SELECT (pg_stat_file('" + archivo + "')).size")) {
            if (fila.next()) {
                tamano = tamano(fila.getLong(1));
            }
        } catch (SQLException e) {
            LOG.info("MEDICION sin el tamaño de la copia: {}", e.getSQLState());
            reponer(admin);
        }
        BaseDeDatosDePrueba.ejecutarEnElContenedor("rm", "-f", archivo);
        return new String[] {salida == 0 ? centesimas(ms) + " s" : "falló (" + salida + ")", tamano};
    }

    // Utilidades

    private static void ejecutar(Connection admin, String sql) {
        try (Statement orden = admin.createStatement()) {
            orden.execute(sql);
        } catch (SQLException e) {
            throw new IllegalStateException("No se pudo ejecutar en el contenedor: " + e.getSQLState(), e);
        }
    }

    private static long cronometrar(Runnable accion) {
        Instant inicio = Instant.now();
        accion.run();
        return Duration.between(inicio, Instant.now()).toMillis();
    }

    private static long ceil(long a, long b) {
        return (a + b - 1) / b;
    }

    private static String ms(long microsegundos) {
        return "%d,%02d".formatted(microsegundos / 1000, microsegundos % 1000 / 10);
    }

    private static String tamano(long bytes) {
        if (bytes >= 1L << 30) {
            return "%d,%02d GB".formatted(bytes >> 30, (bytes % (1L << 30)) * 100 >> 30);
        }
        return "%d MB".formatted(bytes >> 20);
    }

    private static List<Integer> lista(String propiedad, String porOmision) {
        return Arrays.stream(System.getProperty(propiedad, porOmision).split(","))
                .map(String::strip)
                .filter(texto -> !texto.isEmpty())
                .map(Integer::valueOf)
                .toList();
    }

    private static void dormir(Duration duracion) {
        try {
            Thread.sleep(duracion);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
