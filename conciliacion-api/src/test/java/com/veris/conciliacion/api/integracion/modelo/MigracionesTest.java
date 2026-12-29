package com.veris.conciliacion.api.integracion.modelo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.veris.conciliacion.api.integracion.BaseDeDatosDePrueba;
import com.veris.conciliacion.api.integracion.ConfiguracionDePrueba;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationState;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Las migraciones del modelo (TSK-021) sobre PostgreSQL 18.7 real, con los roles de DEC-013. Los casos BD-Tnn llevan
 * el número de DATA_MODEL_VALIDATION §2 (DEC-035); el resto de esos casos los porta TSK-023.
 */
@Tag("integracion")
@SpringBootTest(
        properties = {
            ConfiguracionDePrueba.ALMACEN,
            ConfiguracionDePrueba.PACKS_RUTA,
            ConfiguracionDePrueba.PACKS_COMMIT,
            ConfiguracionDePrueba.ENTRADA_TAMANO,
            ConfiguracionDePrueba.ENTRADA_FILAS,
            ConfiguracionDePrueba.ENTRADA_MIEMBROS,
            ConfiguracionDePrueba.ENTRADA_DESCOMPRIMIDO,
            ConfiguracionDePrueba.ENTRADA_RELACION,
            ConfiguracionDePrueba.CORRIDA_BLOQUE
        })
@DisplayName("Migraciones del modelo (TSK-021)")
class MigracionesTest {

    @DynamicPropertySource
    static void baseDeDatos(DynamicPropertyRegistry registro) {
        BaseDeDatosDePrueba.registrar(registro);
    }

    @Autowired
    private Flyway flyway;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("TSK-021 V001 a V012 y las semillas están aplicadas, sin fallos ni pendientes")
    void migracionesAplicadas() {
        MigrationInfo[] aplicadas = flyway.info().applied();
        assertThat(aplicadas).hasSize(13);
        assertThat(aplicadas).allSatisfy(m -> assertThat(m.getState()).isEqualTo(MigrationState.SUCCESS));
        assertThat(flyway.info().pending()).isEmpty();
    }

    @Test
    @DisplayName("AP-321 La huella de un archivo es única solo entre los no anulados (V008)")
    void huellaUnicaSinAnulados() {
        assertThat(jdbc.queryForObject(
                        "SELECT indexdef FROM pg_indexes WHERE schemaname = 'conciliacion' AND indexname = 'ux_archivos_hash'",
                        String.class))
                .contains("UNIQUE")
                .contains("(hash_sha256)")
                .contains("WHERE (estado <> 'ANULADO'::text)");
    }

    @Test
    @DisplayName(
            "AP-357 Los índices de consulta de la V009: la carga sellada por lote y voucher, y los errores por corte")
    void indicesDeConsulta() {
        assertThat(jdbc.queryForObject(
                        "SELECT indexdef FROM pg_indexes WHERE schemaname = 'conciliacion'"
                                + " AND indexname = 'ix_pax_carga_lote_voucher'",
                        String.class))
                .contains("partidas_abiertas_erp")
                .contains("(archivo_id, lote, voucher, valor)");
        assertThat(jdbc.queryForObject(
                        "SELECT indexdef FROM pg_indexes WHERE schemaname = 'conciliacion'"
                                + " AND indexname = 'ix_err_corte_estado_motivo'",
                        String.class))
                .contains("errores_conciliacion")
                .contains("(corte_id, estado, motivo)");
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM pg_indexes WHERE schemaname = 'conciliacion' AND indexname = 'ix_aud_fecha_id'",
                        Long.class))
                .isZero();
    }

    @Test
    @DisplayName("AP-364 V010: un vale puede tener varios cruces vivos solo si son las líneas de una partida en varias"
            + " líneas, y solo manuales")
    void variasLineas() {
        assertThat(jdbc.queryForObject(
                        "SELECT indexdef FROM pg_indexes WHERE schemaname = 'conciliacion' AND indexname = 'ux_match_tx_vivo'",
                        String.class))
                .contains("UNIQUE")
                .contains("(transaccion_id)")
                .contains("NOT varias_lineas");
        assertThat(jdbc.queryForObject(
                        "SELECT pg_get_constraintdef(oid) FROM pg_constraint WHERE conname = 'ck_match_varias_lineas'",
                        String.class))
                .contains("varias_lineas")
                .contains("MANUAL");
        assertThat(jdbc.queryForObject(
                        "SELECT indexdef FROM pg_indexes WHERE schemaname = 'conciliacion' AND indexname = 'ux_match_cxc_vivo'",
                        String.class))
                .as("una cuenta por cobrar sigue sin poder cruzarse con dos vales (RB-33)")
                .doesNotContain("varias_lineas");
    }

    @Test
    @DisplayName("TSK-021 Una segunda ejecución de Flyway no aplica nada")
    void segundaEjecucionSinCambios() {
        assertThat(flyway.migrate().migrationsExecuted).isZero();
    }

    @Test
    @DisplayName(
            "TSK-021 El esquema tiene los objetos validados: 30 tablas, 2 vistas (V006), 13 funciones y 35 triggers")
    void objetosDelModelo() {
        // Sin las particiones: las crea la aplicación al recibir datos (V002), y la base se comparte con las demás
        // pruebas de la ejecución (P-04), así que su número depende de cuáles se ejecutaron antes.
        assertThat(contar("SELECT count(*) FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace"
                        + " WHERE n.nspname = 'conciliacion' AND c.relkind IN ('r','p') AND NOT c.relispartition"
                        + " AND c.relname NOT LIKE 'batch\\_%' AND c.relname <> 'flyway_schema_history'"))
                .isEqualTo(30);
        assertThat(contar("SELECT count(*) FROM pg_views WHERE schemaname = 'conciliacion'"))
                .isEqualTo(2);
        assertThat(contar("SELECT count(*) FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace"
                        + " WHERE n.nspname = 'conciliacion'"))
                .isEqualTo(13);
        assertThat(contar("SELECT count(*) FROM pg_trigger t JOIN pg_class c ON c.oid = t.tgrelid"
                        + " JOIN pg_namespace n ON n.oid = c.relnamespace"
                        + " WHERE n.nspname = 'conciliacion' AND NOT t.tgisinternal AND c.relkind IN ('r','p')"
                        + " AND NOT c.relispartition"))
                .isEqualTo(35);
    }

    @Test
    @DisplayName("TSK-021 Las semillas (AP-184): 7 marcas, 10 motivos, 8 bancos y el usuario SISTEMA")
    void semillas() {
        assertThat(contar("SELECT count(*) FROM marcas")).isEqualTo(7);
        assertThat(contar("SELECT count(*) FROM motivos_error")).isEqualTo(10);
        assertThat(contar("SELECT count(*) FROM bancos")).isEqualTo(8);
        assertThat(contar("SELECT count(*) FROM bancos WHERE codigo = 'diners' AND es_adquirente"))
                .isEqualTo(1);
        assertThat(contar("SELECT count(*) FROM usuarios WHERE rol = 'SISTEMA'"))
                .isEqualTo(1);
    }

    @Test
    @DisplayName(
            "BD-T144 Las acciones de auditoría están sembradas: las del modelo, las de AP-188, la de AP-364 y las 6 de las"
                    + " cuentas propias (DEC-075; AP-518)")
    void accionesDeAuditoria() {
        assertThat(contar("SELECT count(*) FROM acciones_auditoria")).isEqualTo(51);
    }

    @Test
    @DisplayName("BD-T91 La aplicación no puede borrar cruces (DEC-013)")
    void aplicacionSinBorrado() {
        assertThatThrownBy(() -> jdbc.update("DELETE FROM matches")).hasStackTraceContaining("permission denied");
    }

    @Test
    @DisplayName(
            "AP-369 V011: la aplicación puede borrar cortes, para absorber uno abierto y sin corridas, y ninguna otra"
                    + " tabla de las que borraría un corte")
    void borrarSoloCortes() {
        assertThat(jdbc.queryForObject(
                        "SELECT has_table_privilege(current_user, 'conciliacion.cortes', 'DELETE')", Boolean.class))
                .isTrue();
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM unnest(ARRAY['liquidaciones','transacciones_canonicas','corridas',"
                                + "'errores_conciliacion','exportaciones_erp','archivos_ingestados']) AS t(tabla)"
                                + " WHERE has_table_privilege(current_user, 'conciliacion.' || tabla, 'DELETE')",
                        Integer.class))
                .isZero();
    }

    @Test
    @DisplayName("TSK-021 Las 6 tablas de Spring Batch existen y la aplicación las lee (DEC-013 §2.6)")
    void tablasDeSpringBatch() {
        assertThat(contar("SELECT count(*) FROM pg_tables WHERE schemaname = 'conciliacion'"
                        + " AND tablename LIKE 'batch\\_%'"))
                .isEqualTo(6);
        // Que la aplicación la lea, no que esté vacía: otras pruebas de la misma ejecución lanzan corridas (P-04).
        assertThat(contar("SELECT count(*) FROM batch_job_instance")).isNotNegative();
    }

    @Test
    @DisplayName("BD-T101 El rol de lectura consulta")
    void lecturaConsulta() throws SQLException {
        try (Connection conexion = BaseDeDatosDePrueba.conexionDeLectura();
                Statement orden = conexion.createStatement()) {
            orden.execute("SET search_path = conciliacion");
            assertThat(orden.executeQuery("SELECT count(*) FROM transacciones_canonicas")
                            .next())
                    .isTrue();
        }
    }

    @Test
    @DisplayName("BD-T102 El rol de lectura no inserta")
    void lecturaNoInserta() throws SQLException {
        try (Connection conexion = BaseDeDatosDePrueba.conexionDeLectura();
                Statement orden = conexion.createStatement()) {
            orden.execute("SET search_path = conciliacion");
            assertThatThrownBy(() ->
                            orden.execute("INSERT INTO auditoria (usuario_id, accion) VALUES (1, 'ALERTA_PLAZO')"))
                    .hasMessageContaining("permission denied");
        }
    }

    @Test
    @DisplayName("AP-514 V012: el rol de lectura ve los usuarios, pero no la huella de su contraseña")
    void lecturaSinHuellaDeLaClave() throws SQLException {
        try (Connection conexion = BaseDeDatosDePrueba.conexionDeLectura();
                Statement orden = conexion.createStatement()) {
            orden.execute("SET search_path = conciliacion");
            assertThat(orden.executeQuery("SELECT id, email, rol, bloqueado_hasta FROM usuarios")
                            .next())
                    .isTrue();
            assertThatThrownBy(() -> orden.executeQuery("SELECT clave_hash FROM usuarios"))
                    .hasMessageContaining("permission denied");
        }
    }

    @Test
    @DisplayName("AP-540 Una base nueva trae la cuenta del banco receptor de Diners, sin la que se rechaza su estado de"
            + " cuenta")
    void cuentaDelReceptorDeDiners() {
        // La primera es la que toma la aplicación (CatalogoRepository.cuentaPrincipal); otras pruebas dan de alta más
        assertThat(jdbc.queryForObject("""
                        SELECT c.numero_cuenta FROM cuentas_bancarias c JOIN bancos b ON b.id = c.banco_id
                        WHERE b.codigo = 'pichincha' AND c.es_principal AND c.activo ORDER BY c.id LIMIT 1
                        """, String.class)).isEqualTo("Pichincha – cuenta principal");
    }

    @Test
    @DisplayName(
            "AP-540 Volver a aplicar las semillas no añade otra cuenta a un banco que ya tiene una, aunque sea otra")
    void semillasSinRepetirLaCuenta() throws SQLException {
        try (Connection conexion = BaseDeDatosDePrueba.conexionDelDueno()) {
            conexion.setAutoCommit(false);
            JdbcTemplate dueno = new JdbcTemplate(new SingleConnectionDataSource(conexion, true));
            try {
                dueno.execute("SET LOCAL search_path TO conciliacion");
                dueno.update("UPDATE cuentas_bancarias SET numero_cuenta = 'CTA-SINTETICA-' || id");
                Integer antes = dueno.queryForObject("SELECT count(*) FROM cuentas_bancarias", Integer.class);

                ScriptUtils.executeSqlScript(conexion, new ClassPathResource("db/migration/R__catalogos.sql"));

                assertThat(dueno.queryForObject("SELECT count(*) FROM cuentas_bancarias", Integer.class))
                        .isEqualTo(antes);
            } finally {
                conexion.rollback();
            }
        }
    }

    private Integer contar(String consulta) {
        return jdbc.queryForObject(consulta, Integer.class);
    }
}
