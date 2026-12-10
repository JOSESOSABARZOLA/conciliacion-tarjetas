package com.veris.conciliacion.api.integracion.rendimiento;

import static org.assertj.core.api.Assertions.assertThat;

import com.veris.conciliacion.api.integracion.BaseDeDatosDePrueba;
import com.veris.conciliacion.api.integracion.ConfiguracionDePrueba;
import com.veris.conciliacion.api.integracion.corrida.EscenarioDeConciliacion;
import com.veris.conciliacion.api.integracion.ingesta.ArchivosSinteticos;
import com.veris.conciliacion.api.sinteticos.VolumenSintetico;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaService;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaService;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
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
 * La línea base de las cinco consultas del panel que toca la V009 (AP-323; RNF-008, todavía sin métrica): la página de
 * cruces por confirmar, las otras cuentas por cobrar de su lote y voucher, la página y la cuenta de la bandeja de
 * errores y la página de auditoría, con las variantes reescritas de las tres últimas. Cada consulta se prepara con sus
 * parámetros como la envía la aplicación y se explica con {@code EXPLAIN (ANALYZE, BUFFERS, SETTINGS)} con plan
 * específico y con plan genérico; el resultado queda en {@code target/linea-base-consultas.md}.
 *
 * <p>Sobre el volumen de RNF-004 añade, solo en el contenedor, una historia sintética: cortes anteriores con sus errores
 * cerrados, cruces propuestos con otras cuentas por cobrar de su lote, voucher y valor, y eventos de auditoría de casi
 * dos años. Es volumen de medición, no una previsión.
 *
 * <p>La página de errores se mide también en el corte cuyos errores empiezan más tarde: en producción el corte que
 * se consulta es el más reciente, con los ids más altos, y el recorrido por la clave primaria pasa antes por los de
 * los cortes anteriores (AP-357).
 *
 * <p>No corre con {@code mvn verify}: se pide con {@code -Drendimiento=true}. Los tiempos dependen de la máquina y el
 * contenedor corre con {@code fsync=off}: sirven para comparar antes y después, no como valores absolutos.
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
@DisplayName("Línea base de consultas (AP-323; RNF-008)")
class LineaBaseDeConsultasTest {

    private static final Logger LOG = LoggerFactory.getLogger(LineaBaseDeConsultasTest.class);

    private static final int VALES = Integer.getInteger("medicion.vales", 72_000);
    private static final int VALES_CON_PARTIDA = Integer.getInteger("medicion.vales-con-partida", 48_000);
    private static final int PARTIDAS_SIN_VALE = Integer.getInteger("medicion.partidas-sin-vale", 5_000);
    private static final int CORTES_ANTERIORES = Integer.getInteger("medicion.cortes-anteriores", 25);
    private static final int CRUCES_PROPUESTOS = Integer.getInteger("medicion.cruces-propuestos", 2_000);
    private static final int VALES_CON_OTRAS = Integer.getInteger("medicion.vales-con-otras", 5_000);
    private static final int EVENTOS_DE_AUDITORIA = Integer.getInteger("medicion.auditoria", 1_000_000);
    private static final Duration ESPERA = Duration.ofMinutes(20);

    private static final int TAMANO_DE_PAGINA = 50;
    private static final int OTRAS_POR_CRUCE = 10;
    private static final int REPETICIONES = 3;
    private static final int DIAS_POR_SEMANA = 7;
    private static final String MES_DESDE = "2026-11-01";
    private static final String MES_HASTA = "2026-11-30";
    private static final String MES_INICIO = "2026-11-01 00:00:00-05";
    private static final String MES_FIN = "2026-12-01 00:00:00-05";
    private static final String CUSTOM = "force_custom_plan";
    private static final String GENERICO = "force_generic_plan";

    /** Q1, {@code CrucePropuestoRepository.pagina}: {@code cruces()} con {@code DEL_ESTADO}. */
    private static final String Q1 = """
            PREPARE q1(bigint, text, int, bigint) AS
            SELECT m.id, m.estado, m.regla_aplicada, m.tipo, m.bank_pack_id,
                   t.id AS transaccion_id, t.corte_id, t.liquidacion_id, t.numero_liquidacion,
                   t.lote, t.voucher, t.autorizacion, t.fecha_transaccion, t.valor_bruto,
                   p.id AS partida_id, coalesce(p.valores_originales->>'lote', p.lote) AS partida_lote,
                   coalesce(p.valores_originales->>'voucher', p.voucher) AS partida_voucher,
                   coalesce(p.valores_originales->>'autorizacion', p.autorizacion) AS partida_autorizacion,
                   p.autorizacion AS partida_autorizacion_normalizada, p.fecha AS partida_fecha,
                   p.valor AS partida_valor, p.asiento_erp AS partida_asiento, p.perfil_contable AS partida_perfil,
                   p.identidad_hash AS partida_identidad,
                   (SELECT count(*) FROM corridas c JOIN partidas_abiertas_erp a ON
                        a.archivo_id = c.carga_reporte_id AND a.identidad_unica
                        AND a.lote = t.lote AND a.voucher = t.voucher AND a.valor = t.valor_bruto
                        AND NOT EXISTS (SELECT 1 FROM matches o WHERE o.identidad_hash = a.identidad_hash
                                        AND o.estado IN ('PROPUESTO','CONFIRMADO') AND o.transaccion_id <> t.id)
                        AND NOT EXISTS (SELECT 1 FROM matches r WHERE r.identidad_hash = a.identidad_hash
                                        AND r.estado = 'RECHAZADO' AND r.transaccion_id = t.id)
                    WHERE c.id = m.corrida_id AND a.id <> p.id) AS alternas
            FROM matches m JOIN transacciones_canonicas t ON t.id = m.transaccion_id
            JOIN partidas_abiertas_erp p ON p.id = m.partida_erp_id
            WHERE t.corte_id = $1 AND m.estado = $2
              AND (m.estado <> 'CONFIRMADO' OR m.confirmado_por IS NOT NULL)
            ORDER BY m.id LIMIT $3 OFFSET $4""";

    /** Q2, {@code CrucePropuestoRepository.otrasDelLoteYVoucher}: un parámetro por id, como los expande JdbcClient. */
    private static final String Q2 = """
            PREPARE q2(%s) AS
            SELECT * FROM (SELECT m.id AS match_id, a.lote AS lote_normalizado, a.voucher AS voucher_normalizado,
                   a.id AS partida_id, coalesce(a.valores_originales->>'lote', a.lote) AS partida_lote,
                   coalesce(a.valores_originales->>'voucher', a.voucher) AS partida_voucher,
                   coalesce(a.valores_originales->>'autorizacion', a.autorizacion) AS partida_autorizacion,
                   a.autorizacion AS partida_autorizacion_normalizada, a.fecha AS partida_fecha,
                   a.valor AS partida_valor, a.asiento_erp AS partida_asiento, a.perfil_contable AS partida_perfil,
                   a.identidad_hash AS partida_identidad,
                   EXISTS (SELECT 1 FROM matches o WHERE o.identidad_hash = a.identidad_hash
                           AND o.estado IN ('PROPUESTO','CONFIRMADO') AND o.transaccion_id <> t.id) AS cruzada,
                   row_number() OVER (PARTITION BY m.id ORDER BY a.id) AS orden
              FROM matches m
              JOIN transacciones_canonicas t ON t.id = m.transaccion_id
              JOIN corridas c ON c.id = m.corrida_id
              JOIN partidas_abiertas_erp a ON a.archivo_id = c.carga_reporte_id
               AND a.lote = t.lote AND a.voucher = t.voucher AND a.id <> m.partida_erp_id
              WHERE m.id IN (%s)) otras
            WHERE orden <= $%d ORDER BY match_id, partida_id""";

    private static final String COLUMNAS_DEL_ERROR = "SELECT id, transaccion_id, motivo, detalle,"
            + " CAST(candidatos AS text) AS candidatos, estado, asignado_a, resuelto_match_id FROM errores_conciliacion";

    /** Q3, {@code ErrorConciliacionRepository.pagina} con {@code FILTROS}. */
    private static final String Q3 =
            "PREPARE q3(bigint, text, text, text, text, int, bigint) AS " + COLUMNAS_DEL_ERROR + """
             WHERE corte_id = $1
              AND (CAST($2 AS text) IS NULL OR motivo = CAST($3 AS text))
              AND (CAST($4 AS text) IS NULL OR estado = CAST($5 AS text))
            ORDER BY id LIMIT $6 OFFSET $7""";

    /** Q3′: el {@code WHERE} solo con los filtros presentes. */
    private static final String Q3_REESCRITA = "PREPARE q3r(bigint, int, bigint) AS " + COLUMNAS_DEL_ERROR
            + " WHERE corte_id = $1 ORDER BY id LIMIT $2 OFFSET $3";

    /** Q4, {@code ErrorConciliacionRepository.contar} con {@code FILTROS}. */
    private static final String Q4 = """
            PREPARE q4(bigint, text, text, text, text) AS
            SELECT count(*) FROM errores_conciliacion
            WHERE corte_id = $1
              AND (CAST($2 AS text) IS NULL OR motivo = CAST($3 AS text))
              AND (CAST($4 AS text) IS NULL OR estado = CAST($5 AS text))""";

    private static final String Q4_REESCRITA =
            "PREPARE q4r(bigint, text) AS SELECT count(*) FROM errores_conciliacion WHERE corte_id = $1 AND motivo = $2";

    private static final String COLUMNAS_DEL_EVENTO = """
            SELECT a.id, a.created_at, u.nombre AS usuario, a.banco_id, a.accion,
                   c.descripcion AS accion_descripcion, a.tabla, a.registro_id
            FROM v_auditoria a JOIN usuarios u ON u.id = a.usuario_id
            JOIN acciones_auditoria c ON c.codigo = a.accion
            """;

    /** Q5, {@code AuditoriaRepository.pagina} con {@code donde()} y un rango de fechas. */
    private static final String Q5 = "PREPARE q5(date, date, bigint, int) AS " + COLUMNAS_DEL_EVENTO + """
            WHERE CAST(a.created_at AT TIME ZONE 'America/Guayaquil' AS date) >= $1
              AND CAST(a.created_at AT TIME ZONE 'America/Guayaquil' AS date) <= $2
            ORDER BY a.created_at DESC, a.id DESC OFFSET $3 LIMIT $4""";

    /** Q5′: el rango sobre la columna, con los límites del día en Ecuador calculados fuera. */
    private static final String Q5_REESCRITA =
            "PREPARE q5r(timestamptz, timestamptz, bigint, int) AS " + COLUMNAS_DEL_EVENTO + """
            WHERE a.created_at >= $1 AND a.created_at < $2
            ORDER BY a.created_at DESC, a.id DESC OFFSET $3 LIMIT $4""";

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
    private JdbcTemplate jdbc;

    private final List<String> resumen = new ArrayList<>();
    private final List<String> planes = new ArrayList<>();

    @Test
    @DisplayName("CP-RNF008-1 Línea base de las consultas de cruces por confirmar, errores y auditoría (AP-323)")
    void lineaBase() throws IOException, SQLException {
        EscenarioDeConciliacion escenarios = new EscenarioDeConciliacion(ingesta, corridas, usuarios, jdbc);
        VolumenSintetico.Entrega entrega = VolumenSintetico.generar(
                Path.of(ConfiguracionDePrueba.RUTA_PACKS),
                ArchivosSinteticos.nuevoCorte(),
                ArchivosSinteticos.nuevaSemilla(),
                VALES,
                VALES_CON_PARTIDA,
                PARTIDAS_SIN_VALE);
        long zip = escenarios.recibirEntrega(entrega.zip());
        escenarios.cargarReporte("reporte-de-volumen.xlsx", entrega.reporteBc());
        long corte = escenarios.corteDe(zip);
        escenarios.conciliar(corte, ESPERA);
        long usuario = usuarios.idDelSistema();

        try (Connection dueno = BaseDeDatosDePrueba.conexionDelDueno()) {
            ejecutar(dueno, "SET search_path = conciliacion");
            historia(dueno, corte, usuario);
            ejecutar(
                    dueno,
                    "VACUUM (ANALYZE) partidas_abiertas_erp, errores_conciliacion, auditoria, matches,"
                            + " transacciones_canonicas, corridas, cortes, usuarios, acciones_auditoria");
            String motivo = texto(
                    dueno,
                    "SELECT motivo FROM errores_conciliacion WHERE corte_id = " + corte
                            + " GROUP BY motivo ORDER BY count(*) DESC, motivo LIMIT 1");

            List<Long> cruces = cruces(dueno, corte);
            List<Long> pagina = ids(dueno, "q3", Q3, "EXECUTE q3(" + corte + ", NULL, NULL, NULL, NULL, 50, 0)");
            List<Long> paginaReescrita = ids(dueno, "q3r", Q3_REESCRITA, "EXECUTE q3r(" + corte + ", 50, 0)");
            long cuenta =
                    numero(dueno, "q4", Q4, "EXECUTE q4(%d, '%s', '%s', NULL, NULL)".formatted(corte, motivo, motivo));
            long cuentaReescrita = numero(dueno, "q4r", Q4_REESCRITA, "EXECUTE q4r(%d, '%s')".formatted(corte, motivo));
            List<Long> eventos = ids(dueno, "q5", Q5, "EXECUTE q5('%s', '%s', 0, 50)".formatted(MES_DESDE, MES_HASTA));
            List<Long> eventosReescrita =
                    ids(dueno, "q5r", Q5_REESCRITA, "EXECUTE q5r('%s', '%s', 0, 50)".formatted(MES_INICIO, MES_FIN));

            assertThat(cruces).hasSize(TAMANO_DE_PAGINA);
            assertThat(pagina).hasSize(TAMANO_DE_PAGINA).isEqualTo(paginaReescrita);
            assertThat(cuenta).isPositive().isEqualTo(cuentaReescrita);
            assertThat(eventos).hasSize(TAMANO_DE_PAGINA).isEqualTo(eventosReescrita);

            String q2 = Q2.formatted(
                    "bigint, ".repeat(cruces.size()) + "bigint",
                    IntStream.rangeClosed(1, cruces.size())
                            .mapToObj(n -> "$" + n)
                            .collect(Collectors.joining(", ")),
                    cruces.size() + 1);
            String idsDeLaPagina = cruces.stream().map(String::valueOf).collect(Collectors.joining(", "));

            explicar(dueno, "Q1 cruces por confirmar", Q1, "EXECUTE q1(%d, 'PROPUESTO', 50, 0)".formatted(corte));
            explicar(
                    dueno,
                    "Q2 otras del lote y voucher",
                    q2,
                    "EXECUTE q2(%s, %d)".formatted(idsDeLaPagina, OTRAS_POR_CRUCE));
            explicar(dueno, "Q3 errores, página", Q3, "EXECUTE q3(%d, NULL, NULL, NULL, NULL, 50, 0)".formatted(corte));
            explicar(dueno, "Q3′ errores, página", Q3_REESCRITA, "EXECUTE q3r(%d, 50, 0)".formatted(corte));
            long reciente = Long.parseLong(texto(
                    dueno,
                    "SELECT corte_id FROM errores_conciliacion GROUP BY corte_id ORDER BY min(id) DESC LIMIT 1"));
            explicar(
                    dueno,
                    "Q3 errores, página del corte más reciente",
                    Q3,
                    "EXECUTE q3(%d, NULL, NULL, NULL, NULL, 50, 0)".formatted(reciente));
            explicar(
                    dueno,
                    "Q3′ errores, página del corte más reciente",
                    Q3_REESCRITA,
                    "EXECUTE q3r(%d, 50, 0)".formatted(reciente));
            explicar(
                    dueno,
                    "Q4 errores, cuenta por motivo",
                    Q4,
                    "EXECUTE q4(%d, '%s', '%s', NULL, NULL)".formatted(corte, motivo, motivo));
            explicar(
                    dueno,
                    "Q4′ errores, cuenta por motivo",
                    Q4_REESCRITA,
                    "EXECUTE q4r(%d, '%s')".formatted(corte, motivo));
            explicar(
                    dueno,
                    "Q5 auditoría, página del mes",
                    Q5,
                    "EXECUTE q5('%s', '%s', 0, 50)".formatted(MES_DESDE, MES_HASTA));
            explicar(
                    dueno,
                    "Q5′ auditoría, página del mes",
                    Q5_REESCRITA,
                    "EXECUTE q5r('%s', '%s', 0, 50)".formatted(MES_INICIO, MES_FIN));
            escribir(dueno, corte, motivo);
        }
    }

    /**
     * La historia sintética, solo en el contenedor: cortes anteriores del mismo liquidador con una copia cerrada de los
     * errores del corte medido; cruces del corte que pasan a propuestos; dos cuentas por cobrar más con el lote, el
     * voucher y el valor de la cruzada con cada uno de los primeros vales; y eventos de auditoría, uno por minuto.
     */
    private static void historia(Connection dueno, long corte, long usuario) throws SQLException {
        actualizar(dueno, """
                INSERT INTO cortes (banco_id, fecha_desde, fecha_hasta)
                SELECT c.banco_id, c.fecha_desde - ? * s, c.fecha_hasta - ? * s
                FROM cortes c CROSS JOIN generate_series(1, ?) s WHERE c.id = ?""", DIAS_POR_SEMANA, DIAS_POR_SEMANA, CORTES_ANTERIORES, corte);
        actualizar(dueno, """
                INSERT INTO errores_conciliacion (transaccion_id, origen, corrida_id, corte_id, motivo, detalle,
                                                  candidatos, estado, justificacion, resuelto_por, resuelto_at)
                SELECT e.transaccion_id, e.origen, e.corrida_id, h.id, e.motivo, e.detalle, e.candidatos,
                       'DESCARTADO', 'Historia sintética de la medición', ?, now()
                FROM errores_conciliacion e
                JOIN cortes c ON c.id = e.corte_id
                JOIN cortes h ON h.banco_id = c.banco_id AND h.id <> c.id
                WHERE e.corte_id = ?""", usuario, corte);
        int propuestos = actualizar(dueno, """
                UPDATE matches SET estado = 'PROPUESTO' WHERE id IN (
                  SELECT m.id FROM matches m JOIN transacciones_canonicas t ON t.id = m.transaccion_id
                  WHERE t.corte_id = ? AND m.estado = 'CONFIRMADO' ORDER BY m.id LIMIT ?)""", corte, CRUCES_PROPUESTOS);
        int otras = actualizar(dueno, """
                INSERT INTO partidas_abiertas_erp (archivo_id, banco_id, nro_linea, lote, referencia, autorizacion,
                       voucher, fecha, valor, sede, asiento_erp, perfil_contable, moneda, marca, identidad_hash,
                       identidad_regla, identidad_unica, vigente)
                SELECT p.archivo_id, p.banco_id, b.ultima + row_number() OVER (ORDER BY p.id, g), p.lote, p.referencia,
                       p.autorizacion, p.voucher, p.fecha, p.valor, p.sede, p.asiento_erp || '-' || g,
                       p.perfil_contable, p.moneda, p.marca,
                       encode(sha256(convert_to(p.identidad_hash || ':' || g, 'UTF8')), 'hex'),
                       p.identidad_regla, true, p.vigente
                FROM (SELECT m.partida_erp_id FROM matches m JOIN transacciones_canonicas t ON t.id = m.transaccion_id
                      WHERE t.corte_id = ? ORDER BY m.id LIMIT ?) e
                JOIN partidas_abiertas_erp p ON p.id = e.partida_erp_id
                CROSS JOIN generate_series(1, 2) g
                CROSS JOIN (SELECT max(nro_linea) AS ultima FROM partidas_abiertas_erp) b""", corte, VALES_CON_OTRAS);
        actualizar(dueno, """
                INSERT INTO auditoria (usuario_id, accion, created_at)
                SELECT ?, a.codigos[1 + n % cardinality(a.codigos)],
                       timestamptz '2025-01-01 00:00:00-05' + n * interval '1 minute'
                FROM generate_series(1, ?) n,
                     (SELECT array_agg(codigo ORDER BY codigo) AS codigos FROM acciones_auditoria) a""", usuario, EVENTOS_DE_AUDITORIA);
        LOG.info("MEDICION historia: {} cruces propuestos y {} cuentas por cobrar más", propuestos, otras);
        assertThat(propuestos).isEqualTo(CRUCES_PROPUESTOS);
        assertThat(otras).isEqualTo(2 * VALES_CON_OTRAS);
    }

    /** La primera página de cruces propuestos; al menos uno tiene alternas, o la medición no las ejercita. */
    private static List<Long> cruces(Connection dueno, long corte) throws SQLException {
        ejecutar(dueno, Q1);
        List<Long> ids = new ArrayList<>();
        long conAlternas = 0;
        try (Statement orden = dueno.createStatement();
                ResultSet filas = orden.executeQuery("EXECUTE q1(%d, 'PROPUESTO', 50, 0)".formatted(corte))) {
            while (filas.next()) {
                ids.add(filas.getLong("id"));
                conAlternas += filas.getLong("alternas") > 0 ? 1 : 0;
            }
        }
        ejecutar(dueno, "DEALLOCATE q1");
        assertThat(conAlternas).as("cruces de la página con alternas").isPositive();
        return ids;
    }

    private static List<Long> ids(Connection dueno, String nombre, String preparar, String ejecucion)
            throws SQLException {
        ejecutar(dueno, preparar);
        List<Long> ids = new ArrayList<>();
        try (Statement orden = dueno.createStatement();
                ResultSet filas = orden.executeQuery(ejecucion)) {
            while (filas.next()) {
                ids.add(filas.getLong("id"));
            }
        }
        ejecutar(dueno, "DEALLOCATE " + nombre);
        return ids;
    }

    private static long numero(Connection dueno, String nombre, String preparar, String ejecucion) throws SQLException {
        ejecutar(dueno, preparar);
        long valor = Long.parseLong(texto(dueno, ejecucion));
        ejecutar(dueno, "DEALLOCATE " + nombre);
        return valor;
    }

    /** Prepara la consulta y la explica con plan específico y genérico; de cada uno, la última de las repeticiones. */
    private void explicar(Connection dueno, String consulta, String preparar, String ejecucion) throws SQLException {
        ejecutar(dueno, preparar);
        for (String modo : List.of(CUSTOM, GENERICO)) {
            ejecutar(dueno, "SET plan_cache_mode = " + modo);
            List<String> plan = List.of();
            for (int vez = 0; vez < REPETICIONES; vez++) {
                plan = lineas(dueno, "EXPLAIN (ANALYZE, BUFFERS, SETTINGS) " + ejecucion);
            }
            resumen.add(fila(consulta, modo, plan));
            planes.add("### " + consulta + " — " + modo);
            planes.add("");
            planes.add("```");
            planes.addAll(plan);
            planes.add("```");
            planes.add("");
        }
        ejecutar(dueno, "RESET plan_cache_mode");
        ejecutar(dueno, "DEALLOCATE " + preparar.substring("PREPARE ".length(), preparar.indexOf('(')));
    }

    /** Una fila del resumen: tiempo de ejecución, los recorridos del plan y los búferes del nodo superior. */
    private static String fila(String consulta, String modo, List<String> plan) {
        String ejecucion = plan.stream()
                .filter(linea -> linea.startsWith("Execution Time"))
                .map(linea -> linea.replace("Execution Time: ", ""))
                .findFirst()
                .orElse("—");
        String recorridos = plan.stream()
                .filter(linea -> linea.contains("Scan"))
                .map(linea -> linea.replaceAll("^[\\s>-]+", "").replaceAll("  \\(cost=.*", ""))
                .distinct()
                .collect(Collectors.joining("; "));
        String bufferes = plan.stream()
                .filter(linea -> linea.trim().startsWith("Buffers:"))
                .map(linea -> linea.trim().replace("Buffers: ", ""))
                .findFirst()
                .orElse("—");
        return "| %s | %s | %s | %s | %s |".formatted(consulta, modo, ejecucion, recorridos, bufferes);
    }

    private void escribir(Connection dueno, long corte, String motivo) throws SQLException, IOException {
        List<String> informe = new ArrayList<>();
        informe.add("# Línea base de consultas (AP-323)");
        informe.add("");
        informe.add("- " + texto(dueno, "SELECT version()"));
        informe.add("- Corte medido: %d; motivo más frecuente: %s".formatted(corte, motivo));
        informe.add("- Volumen: %d vales (%d con cuenta por cobrar), %d cuentas por cobrar sin vale"
                .formatted(VALES, VALES_CON_PARTIDA, PARTIDAS_SIN_VALE));
        informe.add("- Historia sintética: %d cortes anteriores, %d cruces propuestos, %d vales con 2 cuentas por"
                        .formatted(CORTES_ANTERIORES, CRUCES_PROPUESTOS, VALES_CON_OTRAS)
                + " cobrar más, %d eventos de auditoría".formatted(EVENTOS_DE_AUDITORIA));
        informe.add("- Cada plan: %d ejecuciones, se anota la última; antes, VACUUM (ANALYZE)".formatted(REPETICIONES));
        informe.add("");
        informe.add("## Filas y tamaños");
        informe.add("");
        informe.add("| Tabla | Filas | Tamaño |");
        informe.add("|---|---|---|");
        informe.addAll(lineas(dueno, """
                SELECT '| ' || relname || ' | ' || reltuples::bigint || ' | ' || pg_size_pretty(pg_table_size(oid))
                       || ' |' FROM pg_class
                WHERE relname IN ('partidas_abiertas_erp', 'errores_conciliacion', 'auditoria') ORDER BY relname"""));
        informe.add("");
        informe.add("| Tabla | Índice | Tamaño |");
        informe.add("|---|---|---|");
        informe.addAll(lineas(dueno, """
                SELECT '| ' || c.relname || ' | ' || i.relname || ' | ' || pg_size_pretty(pg_relation_size(i.oid))
                       || ' |' FROM pg_index x JOIN pg_class i ON i.oid = x.indexrelid JOIN pg_class c ON c.oid = x.indrelid
                WHERE c.relname IN ('partidas_abiertas_erp', 'errores_conciliacion', 'auditoria')
                ORDER BY c.relname, i.relname"""));
        informe.add("");
        informe.add("## Resumen");
        informe.add("");
        informe.add("| Consulta | Plan | Ejecución | Recorridos | Búferes del nodo superior |");
        informe.add("|---|---|---|---|---|");
        informe.addAll(resumen);
        informe.add("");
        informe.add("## Planes");
        informe.add("");
        informe.addAll(planes);
        Files.write(Path.of("target", "linea-base-consultas.md"), informe, StandardCharsets.UTF_8);
        resumen.forEach(linea -> LOG.info("MEDICION {}", linea));
    }

    private static void ejecutar(Connection conexion, String sql) throws SQLException {
        try (Statement orden = conexion.createStatement()) {
            orden.execute(sql);
        }
    }

    private static int actualizar(Connection conexion, String sql, Object... parametros) throws SQLException {
        try (PreparedStatement orden = conexion.prepareStatement(sql)) {
            for (int i = 0; i < parametros.length; i++) {
                orden.setObject(i + 1, parametros[i]);
            }
            return orden.executeUpdate();
        }
    }

    private static String texto(Connection conexion, String sql) throws SQLException {
        try (Statement orden = conexion.createStatement();
                ResultSet filas = orden.executeQuery(sql)) {
            filas.next();
            return filas.getString(1);
        }
    }

    private static List<String> lineas(Connection conexion, String sql) throws SQLException {
        List<String> lineas = new ArrayList<>();
        try (Statement orden = conexion.createStatement();
                ResultSet filas = orden.executeQuery(sql)) {
            while (filas.next()) {
                lineas.add(filas.getString(1));
            }
        }
        return lineas;
    }
}
