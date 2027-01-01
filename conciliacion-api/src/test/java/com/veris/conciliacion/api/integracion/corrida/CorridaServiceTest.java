package com.veris.conciliacion.api.integracion.corrida;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.veris.conciliacion.api.integracion.BaseDeDatosDePrueba;
import com.veris.conciliacion.api.integracion.ConfiguracionDePrueba;
import com.veris.conciliacion.api.integracion.corrida.EscenarioDeConciliacion.Escenario;
import com.veris.conciliacion.api.sinteticos.GeneradorDeSinteticos;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaEnCurso;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaService;
import com.veris.conciliacion.batch.aplicacion.corrida.Etapa;
import com.veris.conciliacion.batch.aplicacion.corrida.LanzamientoNoValido;
import com.veris.conciliacion.batch.aplicacion.cruce.CruceQueryService;
import com.veris.conciliacion.batch.aplicacion.errores.ErrorConciliacionService;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaService;
import com.veris.conciliacion.batch.aplicacion.parametros.BankPackQueryService;
import com.veris.conciliacion.batch.aplicacion.parametros.PackDesplegado;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import com.veris.conciliacion.batch.corrida.PasosDeLaCorrida;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * La corrida de Diners de punta a punta (HU-019, HU-021, HU-024, HU-026, HU-036, HU-062; AP-191) sobre PostgreSQL 18.7
 * real, con la entrega y el reporte de BC del generador (TSK-040): 19 vales en 5 bloques y 20 partidas. Cada prueba
 * usa su propio corte. Datos sintéticos, pendientes de validar con real.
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
@DisplayName("Corrida de conciliación de Diners (HU-019, HU-021, HU-024, HU-026, HU-036, HU-062)")
class CorridaServiceTest {

    private static final String DINERS = EscenarioDeConciliacion.DINERS;
    private static final int VALES = 19;
    private static final int LIQUIDACIONES = 5;
    /** El resultado esperado de los casos del generador (casos-<corte>.md), con las decisiones de AP-191. */
    private static final Map<String, Integer> ESTADOS_ESPERADOS =
            Map.of("CONCILIADA", 14, "NO_CUADRADA", 4, "RECHAZADA", 1);

    /** Con el reporte de las novedades de caja: un vale con otra autorización, conciliado (AP-542), y otro en colisión. */
    private static final Map<String, Integer> ESTADOS_CON_NOVEDADES =
            Map.of("CONCILIADA", 13, "NO_CUADRADA", 5, "RECHAZADA", 1);

    private static final Map<String, Integer> MOTIVOS_ESPERADOS =
            Map.of("SIN_REGISTRO", 2, "COLISION", 1, "DIF_VALOR_CENTAVOS", 1, "RECHAZO_BANCO", 1);

    @DynamicPropertySource
    static void baseDeDatos(DynamicPropertyRegistry registro) {
        BaseDeDatosDePrueba.registrar(registro);
    }

    @Autowired
    private IngestaService ingesta;

    @Autowired
    private CorridaService corridas;

    @Autowired
    private CorridaQueryService consultas;

    @Autowired
    private PasosDeLaCorrida pasos;

    @Autowired
    private CruceQueryService cruces;

    @Autowired
    private BankPackQueryService packs;

    @Autowired
    private UsuarioQueryService usuarios;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private EstadoDeCuentaQueryService estadoDeCuenta;

    @Autowired
    private ErrorConciliacionService errores;

    @TempDir
    private Path salida;

    private EscenarioDeConciliacion escenarios() {
        return new EscenarioDeConciliacion(ingesta, corridas, usuarios, jdbc);
    }

    private Escenario escenario() throws IOException {
        return escenarios().preparar(salida);
    }

    private long conciliar(Escenario escenario) {
        return escenarios().conciliar(escenario);
    }

    private String estado(long corrida) {
        return escenarios().estado(corrida);
    }

    private Map<String, Integer> estadosDeLosVales(Escenario escenario) {
        return contarPor(
                "SELECT t.estado, count(*) FROM transacciones_canonicas t JOIN archivos_ingestados a"
                        + " ON a.id = t.archivo_id WHERE a.archivo_padre_id = ? GROUP BY t.estado",
                escenario.zip());
    }

    /**
     * Los errores abiertos del corte de la corrida, por motivo: los rechazos del liquidador los registra la preparación y
     * los demás, la conciliación (AP-293).
     */
    private Map<String, Integer> motivosAbiertos(long corrida) {
        return contarPor(
                "SELECT motivo, count(*) FROM errores_conciliacion"
                        + " WHERE corte_id = (SELECT corte_id FROM corridas WHERE id = ?) AND estado = 'ABIERTO'"
                        + " GROUP BY motivo",
                corrida);
    }

    /** La última preparación del corte de una corrida (AP-293). */
    private long preparacionDe(long corrida) {
        return jdbc.queryForObject(
                "SELECT max(id) FROM corridas WHERE tipo = 'PREPARACION'"
                        + " AND corte_id = (SELECT corte_id FROM corridas WHERE id = ?)",
                Long.class,
                corrida);
    }

    private Map<String, Integer> contarPor(String consulta, long id) {
        Map<String, Integer> cuentas = new TreeMap<>();
        jdbc.query(consulta, (RowCallbackHandler) fila -> cuentas.put(fila.getString(1), fila.getInt(2)), id);
        return cuentas;
    }

    private int contar(String consulta, Object... parametros) {
        return jdbc.queryForObject(consulta, Integer.class, parametros);
    }

    @Test
    @DisplayName("CP-019-01-2 La corrida concilia la entrega de punta a punta, sella lo que usó y la ecuación cuadra")
    void deCaboARabo() throws IOException {
        Escenario escenario = escenario();

        long corrida = conciliar(escenario);

        assertThat(estado(corrida)).isEqualTo("COMPLETADA");
        assertThat(estadosDeLosVales(escenario)).isEqualTo(ESTADOS_ESPERADOS);
        Map<String, Object> sello = jdbc.queryForMap(
                "SELECT bank_pack_id, carga_reporte_id, corte_id, job_instance_id, git_commit FROM corridas WHERE id = ?",
                corrida);
        PackDesplegado pack = packs.packDe(DINERS).orElseThrow();
        assertThat(sello)
                .containsEntry("bank_pack_id", pack.bankPackId())
                .containsEntry("carga_reporte_id", escenario.reporte())
                .containsEntry("corte_id", escenario.corteId())
                .containsEntry("git_commit", pack.pack().ref().gitCommit());
        assertThat(sello.get("job_instance_id")).isNotNull();
        assertThat(contar("SELECT count(*) FROM corrida_archivos WHERE corrida_id = ?", corrida))
                .isEqualTo(3);
        assertThat(jdbc.queryForList(
                        "SELECT DISTINCT estado FROM archivos_ingestados WHERE archivo_padre_id = ?",
                        String.class,
                        escenario.zip()))
                .containsExactly("PROCESADO");
        assertThat(contar(
                        "SELECT count(*) FROM auditoria WHERE tabla = 'corridas' AND registro_id = ?"
                                + " AND accion IN ('CORRIDA_INICIADA','CORRIDA_FINALIZADA')",
                        corrida))
                .isEqualTo(2);
    }

    @Test
    @DisplayName("CP-019-01-7 La preparación normaliza, separa los rechazados y calcula sin el reporte del ERP: los"
            + " vales válidos esperan al banco y la ecuación cuadra (AP-293)")
    void preparacion() throws IOException {
        Escenario escenario = escenario();

        long corrida = escenarios().prepararElCorte(escenario);

        assertThat(estado(corrida)).isEqualTo("COMPLETADA");
        Map<String, Object> sello =
                jdbc.queryForMap("SELECT tipo, carga_reporte_id FROM corridas WHERE id = ?", corrida);
        assertThat(sello).containsEntry("tipo", "PREPARACION");
        assertThat(sello.get("carga_reporte_id")).isNull();
        assertThat(estadosDeLosVales(escenario)).isEqualTo(Map.of("NORMALIZADA", VALES - 1, "RECHAZADA", 1));
        assertThat(motivosAbiertos(corrida)).isEqualTo(Map.of("RECHAZO_BANCO", 1));
        assertThat(contar("SELECT count(DISTINCT transaccion_id) FROM calculos WHERE corrida_id = ?", corrida))
                .isEqualTo(VALES);
        assertThat(jdbc.queryForMap(
                        "SELECT (resultados->'conteos'->>'esperando_banco')::int AS esperando,"
                                + " (resultados->'conteos'->>'rechazadas')::int AS rechazadas,"
                                + " (resultados->'conteos'->>'conciliadas')::int AS conciliadas,"
                                + " (resultados->>'cuadra_conteo')::boolean AND (resultados->>'cuadra_monto')::boolean"
                                + " AS cuadra FROM corridas WHERE id = ?",
                        corrida))
                .containsEntry("esperando", VALES - 1)
                .containsEntry("rechazadas", 1)
                .containsEntry("conciliadas", 0)
                .containsEntry("cuadra", true);
        assertThat(jdbc.queryForList(
                        "SELECT DISTINCT estado FROM archivos_ingestados WHERE archivo_padre_id = ?",
                        String.class,
                        escenario.zip()))
                .containsExactly("PROCESADO");
        assertThat(consultas.ultimaCompletada(escenario.corteId()))
                .as("la preparación no cuenta como conciliación para exportar ni para el tablero")
                .isEmpty();
        assertThatThrownBy(() -> jdbc.update(
                        "INSERT INTO corridas (banco_id, bank_pack_id, pack_version, git_commit, pack_hash,"
                                + " schema_version, corte_id, tipo, estado, created_by)"
                                + " SELECT banco_id, bank_pack_id, pack_version, git_commit, pack_hash, schema_version,"
                                + " corte_id, 'CONCILIACION', 'FALLIDA', created_by FROM corridas WHERE id = ?",
                        corrida))
                .as("solo la preparación va sin el reporte del ERP (V007)")
                .hasMessageContaining("ck_corr_carga");
    }

    /** Una versión anterior del pack de Diners en {@code bank_packs}, que ya no está desplegada (HC-08). */
    private long packAnterior(PackDesplegado habilitado, String version) {
        Map<String, Object> vigente = jdbc.queryForMap(
                "SELECT banco_id, config::text AS config FROM bank_packs WHERE id = ?", habilitado.bankPackId());
        return jdbc.queryForObject(
                "INSERT INTO bank_packs (ambito, banco_id, pack_version, git_commit, pack_hash, schema_version, config,"
                        + " desplegado_at) VALUES ('LIQUIDADOR', ?, ?, 'prueba', ?, 1, CAST(? AS jsonb),"
                        + " now() - interval '1 day') RETURNING id",
                Long.class,
                vigente.get("banco_id"),
                version,
                (UUID.randomUUID().toString() + UUID.randomUUID()).replace("-", ""),
                vigente.get("config"));
    }

    private static String versionAnterior() {
        return "0.0.1-anterior-" + UUID.randomUUID();
    }

    private long primeraLiquidacion(Escenario escenario) {
        return jdbc.queryForObject(
                "SELECT min(id) FROM archivos_ingestados WHERE archivo_padre_id = ? AND tipo = 'LIQUIDACION'",
                Long.class,
                escenario.zip());
    }

    @Test
    @DisplayName(
            "CP-019-01-4 Tras una corrida fallida por un pack que ya no está desplegado, relanzarla vuelve a validar"
                    + " los insumos con el habilitado, lo avisa en el resultado y concilia igual (HC-08; AP-282)")
    void insumosConUnPackAnterior() throws IOException {
        Escenario escenario = escenario();
        PackDesplegado habilitado = packs.packDe(DINERS).orElseThrow();
        String version = versionAnterior();
        long anterior = packAnterior(habilitado, version);
        int liquidaciones = jdbc.update(
                "UPDATE archivos_ingestados SET bank_pack_id = ?, estado = 'ERROR_PROCESO'"
                        + " WHERE archivo_padre_id = ? AND tipo = 'LIQUIDACION'",
                anterior,
                escenario.zip());

        long corrida = conciliar(escenario);

        assertThat(estado(corrida)).isEqualTo("COMPLETADA");
        assertThat(estadosDeLosVales(escenario)).isEqualTo(ESTADOS_ESPERADOS);
        assertThat(contar(
                        "SELECT count(*) FROM archivos_ingestados WHERE archivo_padre_id = ? AND tipo = 'LIQUIDACION'"
                                + " AND bank_pack_id = ? AND estado = 'PROCESADO'",
                        escenario.zip(),
                        habilitado.bankPackId()))
                .as("cada insumo quedó sellado con el pack habilitado")
                .isEqualTo(liquidaciones);
        assertThat(jdbc.queryForList(
                        "SELECT aviso FROM corridas, jsonb_array_elements_text(resultados->'avisos') AS aviso"
                                + " WHERE id = ? AND aviso LIKE '%se volvió a validar%'",
                        String.class, preparacionDe(corrida)))
                .hasSize(liquidaciones)
                .allSatisfy(aviso -> assertThat(aviso)
                        .contains("con el pack " + habilitado.pack().ref().packVersion())
                        .contains("se había validado con el " + version));
        assertThat(contar(
                        "SELECT count(*) FROM auditoria WHERE accion = 'ARCHIVO_VALIDADO'"
                                + " AND contexto->>'pack_anterior' = ?",
                        Long.toString(anterior)))
                .isEqualTo(liquidaciones);
    }

    @Test
    @DisplayName("CP-019-01-5 Un insumo validado con un pack que ya no está desplegado y que no pasa con el habilitado"
            + " impide lanzar la preparación, y no cambia nada (AP-282)")
    void insumoQueYaNoPasa() throws IOException {
        Escenario escenario = escenario();
        PackDesplegado habilitado = packs.packDe(DINERS).orElseThrow();
        long anterior = packAnterior(habilitado, versionAnterior());
        long archivo = primeraLiquidacion(escenario);
        Map<String, Object> antes = jdbc.queryForMap(
                "SELECT nombre_original, CAST(metadatos AS text) AS metadatos FROM archivos_ingestados WHERE id = ?",
                archivo);
        int corridasDelCorte = contar("SELECT count(*) FROM corridas WHERE corte_id = ?", escenario.corteId());
        // El nombre de un archivo deshabilitado en el pack habilitado (AP-253): ya no pasa su validación
        jdbc.update(
                "UPDATE archivos_ingestados SET bank_pack_id = ?, nombre_original = ? WHERE id = ?",
                anterior,
                "LIQUIDADOS_" + "DI.XLS",
                archivo);
        try {
            assertThatThrownBy(
                            () -> corridas.lanzar(DINERS, escenario.corteId(), Etapa.PREPARAR, usuarios.idDelSistema()))
                    .isInstanceOfSatisfying(
                            LanzamientoNoValido.class,
                            error -> assertThat(error.motivo())
                                    .isEqualTo(LanzamientoNoValido.Motivo.INSUMO_CON_OTRO_PACK))
                    .hasMessageContaining("no pasa con el habilitado")
                    .hasMessageContaining("Anúlelo");
            assertThat(jdbc.queryForMap(
                            "SELECT bank_pack_id, CAST(metadatos AS text) AS metadatos FROM archivos_ingestados"
                                    + " WHERE id = ?",
                            archivo))
                    .as("el archivo sigue como estaba")
                    .containsEntry("bank_pack_id", anterior)
                    .containsEntry("metadatos", antes.get("metadatos"));
            assertThat(contar("SELECT count(*) FROM corridas WHERE corte_id = ?", escenario.corteId()))
                    .isEqualTo(corridasDelCorte);
        } finally {
            jdbc.update(
                    "UPDATE archivos_ingestados SET bank_pack_id = ?, nombre_original = ? WHERE id = ?",
                    habilitado.bankPackId(),
                    antes.get("nombre_original"),
                    archivo);
        }
    }

    @Test
    @DisplayName("CP-019-01-6 Un insumo ya normalizado con un pack que ya no está desplegado, en una corrida que falló,"
            + " impide lanzar la preparación: sus vales no se vuelven a normalizar (D2 de AP-282)")
    void insumoYaNormalizadoConOtroPack() throws IOException {
        Escenario escenario = escenario();
        PackDesplegado habilitado = packs.packDe(DINERS).orElseThrow();
        String version = versionAnterior();
        long anterior = packAnterior(habilitado, version);
        long archivo = primeraLiquidacion(escenario);
        jdbc.update(
                "UPDATE archivos_ingestados SET bank_pack_id = ?, estado = 'ERROR_PROCESO', total_registros = 0"
                        + " WHERE id = ?",
                anterior,
                archivo);
        try {
            assertThatThrownBy(
                            () -> corridas.lanzar(DINERS, escenario.corteId(), Etapa.PREPARAR, usuarios.idDelSistema()))
                    .isInstanceOf(LanzamientoNoValido.class)
                    .hasMessageContaining("ya se normalizó con el pack " + version)
                    .hasMessageContaining("vuelva a desplegar el pack " + version);
            assertThat(jdbc.queryForObject(
                            "SELECT bank_pack_id FROM archivos_ingestados WHERE id = ?", Long.class, archivo))
                    .isEqualTo(anterior);
        } finally {
            jdbc.update(
                    "UPDATE archivos_ingestados SET bank_pack_id = ?, estado = 'VALIDADO', total_registros = NULL"
                            + " WHERE id = ?",
                    habilitado.bankPackId(),
                    archivo);
        }
    }

    @Test
    @DisplayName("CP-024-01-2 La ecuación de control de la corrida cuadra en conteo y en monto, con cada término")
    void ecuacionDeControl() throws IOException {
        Escenario escenario = escenario();

        long corrida = conciliar(escenario);

        Map<String, Object> resultados = jdbc.queryForMap(
                "SELECT (resultados->>'cuadra_conteo')::boolean AS cuadra_conteo,"
                        + " (resultados->>'cuadra_monto')::boolean AS cuadra_monto,"
                        + " (resultados->'conteos'->>'total')::int AS total,"
                        + " (resultados->'conteos'->>'conciliadas')::int AS conciliadas,"
                        + " (resultados->'conteos'->>'errores_abiertos')::int AS errores,"
                        + " (resultados->'conteos'->>'rechazadas')::int AS rechazadas,"
                        + " resultados->'montos'->>'total' AS monto_total"
                        + " FROM corridas WHERE id = ?",
                corrida);
        BigDecimal valorDeLosVales = jdbc.queryForObject(
                "SELECT sum(t.valor_bruto) FROM transacciones_canonicas t JOIN archivos_ingestados a"
                        + " ON a.id = t.archivo_id WHERE a.archivo_padre_id = ?",
                BigDecimal.class,
                escenario.zip());
        assertThat(resultados)
                .containsEntry("cuadra_conteo", true)
                .containsEntry("cuadra_monto", true)
                .containsEntry("total", VALES)
                .containsEntry("conciliadas", 14)
                .containsEntry("errores", 4)
                .containsEntry("rechazadas", 1);
        assertThat(new BigDecimal((String) resultados.get("monto_total")))
                .as("el total es el que declara el banco en sus registros de total (AP-191, decisión 6)")
                .isEqualByComparingTo(valorDeLosVales);
    }

    @Test
    @DisplayName("CP-035-02-12 El rechazo del liquidador dice su causal y lo que dice de ella el catálogo del pack"
            + " (AP-280)")
    void rechazoConSuCausal() throws IOException {
        Escenario escenario = escenario();

        long corrida = conciliar(escenario);

        assertThat(jdbc.queryForObject(
                        "SELECT e.detalle FROM errores_conciliacion e JOIN transacciones_canonicas t"
                                + " ON t.id = e.transaccion_id"
                                + " WHERE e.corrida_id = ? AND e.motivo = 'RECHAZO_BANCO' AND t.causal_rechazo = '1'",
                        String.class,
                        preparacionDe(corrida)))
                .as("la causal sintética 1 está en el catálogo que entregó VERIS")
                .isEqualTo("Rechazado por el liquidador con la causal 1, «PRODUCTO ESPECIAL»: no entra en el cruce");
    }

    @Test
    @DisplayName("CP-036-01-3 Todo vale no cruzado queda con su motivo, y los errores se agrupan por motivo")
    void erroresConMotivo() throws IOException {
        Escenario escenario = escenario();

        long corrida = conciliar(escenario);

        assertThat(motivosAbiertos(corrida)).isEqualTo(MOTIVOS_ESPERADOS);
        assertThat(contar(
                        "SELECT count(*) FROM errores_conciliacion WHERE corrida_id = ? AND motivo = 'COLISION'"
                                + " AND jsonb_array_length(candidatos) = 2",
                        corrida))
                .as("la colisión guarda sus dos candidatas (CA-021-01)")
                .isOne();
        assertThat(contar(
                        "SELECT count(*) FROM errores_conciliacion e JOIN transacciones_canonicas t"
                                + " ON t.id = e.transaccion_id WHERE e.corrida_id = ? AND t.estado = 'NORMALIZADA'",
                        corrida))
                .as("ningún vale con error queda sin clasificar")
                .isZero();
    }

    @Test
    @DisplayName(
            "CP-019-01-3 Cada cruce guarda su regla, es exacto y no repite cuenta por cobrar; también la de otro banco")
    void cruces() throws IOException {
        Escenario escenario = escenario();

        long corrida = conciliar(escenario);

        assertThat(contar(
                        "SELECT count(*) FROM matches WHERE corrida_id = ? AND tipo = 'EXACTO'"
                                + " AND estado = 'CONFIRMADO' AND regla_aplicada = 'vale-cxc'",
                        corrida))
                .isEqualTo(14);
        assertThat(contar(
                        "SELECT count(*) - count(DISTINCT identidad_hash) FROM matches WHERE corrida_id = ?", corrida))
                .as("ninguna cuenta por cobrar con dos vales (CA-019-03)")
                .isZero();
        assertThat(contar(
                        "SELECT count(*) FROM matches m JOIN partidas_abiertas_erp p ON p.id = m.partida_erp_id"
                                + " WHERE m.corrida_id = ? AND p.cuenta_ruc_liquidador = 'CXC-SINTETICA-PACIFICARD'",
                        corrida))
                .as("la partida registrada bajo otro banco se encuentra y se concilia (RB-17; AP-191, decisión 3)")
                .isOne();
    }

    @Test
    @DisplayName("CP-019-02-7 Un vale con otra autorización en caja se concilia solo por el segundo nivel, que queda"
            + " registrado; la ecuación lo cuenta entre los conciliados y cuadra (AP-542)")
    void segundoNivel() throws IOException {
        Escenario escenario = escenario();
        escenarios().cargarReporteConNovedadesDeCaja(escenario);

        long corrida = conciliar(escenario);

        assertThat(estado(corrida)).isEqualTo("COMPLETADA");
        assertThat(estadosDeLosVales(escenario)).isEqualTo(ESTADOS_CON_NOVEDADES);
        assertThat(contar(
                        "SELECT count(*) FROM matches WHERE corrida_id = ? AND tipo = 'EXACTO'"
                                + " AND estado = 'CONFIRMADO' AND regla_aplicada = 'vale-cxc-por-fecha'"
                                + " AND confirmado_por IS NULL",
                        corrida))
                .as("el cruce guarda su nivel y que no lo confirmó una persona (CA-019-02)")
                .isOne();
        assertThat(contar(
                        "SELECT count(*) FROM matches WHERE corrida_id = ? AND tipo = 'EXACTO'"
                                + " AND estado = 'CONFIRMADO' AND regla_aplicada = 'vale-cxc'",
                        corrida))
                .isEqualTo(12);
        assertThat(contar(
                        "SELECT count(*) - count(DISTINCT identidad_hash) FROM matches WHERE corrida_id = ?", corrida))
                .as("ninguna cuenta por cobrar con dos vales, entre los dos niveles (CA-019-03)")
                .isZero();
        Map<String, Object> resultados = jdbc.queryForMap(
                "SELECT (resultados->>'cuadra_conteo')::boolean AS cuadra_conteo,"
                        + " (resultados->>'cuadra_monto')::boolean AS cuadra_monto,"
                        + " (resultados->'conteos'->>'conciliadas')::int AS conciliadas,"
                        + " (resultados->'conteos'->>'propuestas_debiles')::int AS debiles,"
                        + " (resultados->'conteos'->>'errores_abiertos')::int AS errores"
                        + " FROM corridas WHERE id = ?",
                corrida);
        assertThat(resultados)
                .containsEntry("cuadra_conteo", true)
                .containsEntry("cuadra_monto", true)
                .containsEntry("conciliadas", 13)
                .containsEntry("debiles", 0)
                .containsEntry("errores", 5);
    }

    @Test
    @DisplayName("CP-020-01-3 Con otra autorización y otra cuenta por cobrar de su lote y su voucher, el vale no se"
            + " concilia solo: queda propuesto, débil, para una persona (AP-542)")
    void segundoNivelConDuda() throws IOException {
        Escenario escenario = escenario();
        escenarios().cargarReporteConNovedadesDeCajaYOtraCandidata(escenario);

        long corrida = conciliar(escenario);

        assertThat(estadosDeLosVales(escenario))
                .isEqualTo(Map.of("CONCILIADA", 12, "PROPUESTA_DEBIL", 1, "NO_CUADRADA", 5, "RECHAZADA", 1));
        assertThat(contar(
                        "SELECT count(*) FROM matches WHERE corrida_id = ? AND tipo = 'DEBIL' AND estado = 'PROPUESTO'"
                                + " AND regla_aplicada = 'vale-cxc-por-fecha' AND confirmado_por IS NULL",
                        corrida))
                .isOne();
        assertThat(contar(
                        "SELECT count(*) FROM errores_conciliacion e JOIN transacciones_canonicas t"
                                + " ON t.id = e.transaccion_id WHERE e.corrida_id = ? AND t.estado = 'PROPUESTA_DEBIL'",
                        corrida))
                .as("una propuesta no es un error: no va a la bandeja de errores")
                .isZero();
    }

    @Test
    @DisplayName(
            "CP-021-01-9 Un vale con dos cuentas por cobrar con sus llaves y solo una con su importe queda propuesto,"
                    + " débil y sin conciliar, para una persona; la otra colisión del corte sigue en la bandeja (AP-266)")
    void colisionConUnaSolaDeSuImporte() throws IOException {
        Escenario escenario = escenario();
        escenarios().cargarReporteConOtraDeOtroImporte(escenario);

        long corrida = conciliar(escenario);

        assertThat(estado(corrida)).isEqualTo("COMPLETADA");
        assertThat(estadosDeLosVales(escenario))
                .isEqualTo(Map.of("CONCILIADA", 13, "PROPUESTA_DEBIL", 1, "NO_CUADRADA", 4, "RECHAZADA", 1));
        assertThat(motivosAbiertos(corrida))
                .as("la colisión de dos cuentas por cobrar con el mismo importe sigue siendo colisión")
                .isEqualTo(MOTIVOS_ESPERADOS);
        assertThat(jdbc.queryForMap(
                        "SELECT m.tipo, m.regla_aplicada AS regla, m.confirmado_por IS NULL AS sin_persona,"
                                + " p.valor = t.valor_bruto AS de_su_importe, t.estado AS vale,"
                                + " (SELECT count(*) FROM partidas_abiertas_erp o WHERE o.archivo_id = p.archivo_id"
                                + " AND o.lote = p.lote AND o.voucher = p.voucher AND o.autorizacion = p.autorizacion)"
                                + " AS con_sus_llaves"
                                + " FROM matches m JOIN transacciones_canonicas t ON t.id = m.transaccion_id"
                                + " JOIN partidas_abiertas_erp p ON p.id = m.partida_erp_id"
                                + " WHERE m.corrida_id = ? AND m.estado = 'PROPUESTO'",
                        corrida))
                .as("débil aunque su nivel concilie solo: la base exige que lo confirme una persona")
                .containsEntry("tipo", "DEBIL")
                .containsEntry("regla", "vale-cxc")
                .containsEntry("sin_persona", true)
                .containsEntry("de_su_importe", true)
                .containsEntry("vale", "PROPUESTA_DEBIL")
                .containsEntry("con_sus_llaves", 2L);
        assertThat(jdbc.queryForMap(
                        "SELECT (resultados->>'cuadra_conteo')::boolean AS cuadra_conteo,"
                                + " (resultados->>'cuadra_monto')::boolean AS cuadra_monto,"
                                + " (resultados->'conteos'->>'conciliadas')::int AS conciliadas,"
                                + " (resultados->'conteos'->>'propuestas_debiles')::int AS debiles,"
                                + " (resultados->'conteos'->>'errores_abiertos')::int AS errores"
                                + " FROM corridas WHERE id = ?",
                        corrida))
                .containsEntry("cuadra_conteo", true)
                .containsEntry("cuadra_monto", true)
                .containsEntry("conciliadas", 13)
                .containsEntry("debiles", 1)
                .containsEntry("errores", 4);
    }

    @Test
    @DisplayName(
            "CP-021-01-4 Una cuenta por cobrar repetida en el reporte deja su vale en colisión, con sus dos líneas")
    void partidaRepetida() throws IOException {
        Escenario escenario = escenario();
        long reporte = escenarios().cargarReporteConNovedadesDeCaja(escenario);

        long corrida = conciliar(escenario);

        assertThat(contar(
                        "SELECT count(*) FROM partidas_abiertas_erp WHERE archivo_id = ? AND NOT identidad_unica",
                        reporte))
                .isEqualTo(2);
        assertThat(motivosAbiertos(corrida))
                .as("antes ese vale quedaba sin registro: la línea repetida no entraba en el cruce")
                .isEqualTo(Map.of("SIN_REGISTRO", 2, "COLISION", 2, "DIF_VALOR_CENTAVOS", 1, "RECHAZO_BANCO", 1));
        assertThat(contar(
                        "SELECT count(*) FROM errores_conciliacion WHERE corrida_id = ? AND motivo = 'COLISION'"
                                + " AND jsonb_array_length(candidatos) = 2",
                        corrida))
                .isEqualTo(2);
        assertThat(contar(
                        "SELECT count(*) FROM matches m JOIN partidas_abiertas_erp p ON p.id = m.partida_erp_id"
                                + " WHERE m.corrida_id = ? AND NOT p.identidad_unica",
                        corrida))
                .as("una cuenta por cobrar repetida nunca se cruza sola (DEC-006 p. 2)")
                .isZero();
    }

    @Test
    @DisplayName(
            "CP-019-03-3 Lo ya cruzado se busca solo entre las cuentas por cobrar de la carga sellada: no crece con"
                    + " el histórico, y una identidad sigue cruzada en la carga siguiente (DEC-006 p. 2 y 3)")
    void identidadesCruzadasDeLaCarga() throws IOException {
        Escenario escenario = escenario();
        long corrida = conciliar(escenario);
        List<Long> insumos = jdbc.queryForList(
                "SELECT id FROM archivos_ingestados WHERE archivo_padre_id = ? ORDER BY id",
                Long.class,
                escenario.zip());
        List<String> cruzadas = jdbc.queryForList(
                "SELECT m.identidad_hash FROM matches m JOIN transacciones_canonicas t ON t.id = m.transaccion_id"
                        + " WHERE t.corte_id = ? AND m.estado = 'CONFIRMADO'",
                String.class,
                escenario.corteId());
        List<String> lasDelPrimerInsumo = jdbc.queryForList(
                "SELECT m.identidad_hash FROM matches m JOIN transacciones_canonicas t ON t.id = m.transaccion_id"
                        + " WHERE t.archivo_id = ? AND m.estado = 'CONFIRMADO'",
                String.class,
                insumos.getFirst());
        assertThat(cruzadas).hasSize(14);

        assertThat(cruces.identidadesCruzadasPorOtrasCorridas(escenario.reporte(), corrida))
                .as("los cruces de la propia corrida no cuentan: clasificar ve lo mismo que cruzar (AP-293)")
                .isEmpty();
        assertThat(cruces.identidadesCruzadasPorOtrasCorridas(escenario.reporte(), -1L))
                .as("para otra corrida, todas ya están cruzadas, también las del primer insumo")
                .containsExactlyInAnyOrderElementsOf(cruzadas)
                .containsAll(lasDelPrimerInsumo);
        assertThat(cruces.identidadesCruzadas(escenario.reporte())).containsExactlyInAnyOrderElementsOf(cruzadas);

        long siguiente = escenarios().cargarReporteConElRegistroDeCaja(escenario);
        assertThat(cruces.identidadesCruzadas(siguiente))
                .as("la identidad no cambia entre cargas: sigue cruzada en la siguiente")
                .containsExactlyInAnyOrderElementsOf(cruzadas);

        Escenario otro = escenario();
        assertThat(cruces.identidadesCruzadas(otro.reporte()))
                .as("la carga de otra entrega no trae esas cuentas por cobrar: sus cruces no se leen")
                .doesNotContainAnyElementsOf(cruzadas);
    }

    @Test
    @DisplayName("AP-191 Los cálculos de cada vale salen de su archivo, sin tasa, y suman lo de sus liquidaciones; los"
            + " guarda la preparación (AP-293)")
    void calculos() throws IOException {
        Escenario escenario = escenario();

        long corrida = preparacionDe(conciliar(escenario));

        assertThat(contar(
                        "SELECT count(*) FROM calculos WHERE corrida_id = ? AND concepto = 'COMISION'"
                                + " AND tasa IS NULL AND regla = 'viene_en_archivo' AND vigente",
                        corrida))
                .isEqualTo(VALES);
        BigDecimal comisiones = jdbc.queryForObject(
                "SELECT sum(valor) FROM calculos WHERE corrida_id = ? AND concepto = 'COMISION'",
                BigDecimal.class,
                corrida);
        BigDecimal deLasLiquidaciones = jdbc.queryForObject(
                "SELECT sum(l.total_comision) FROM liquidaciones l JOIN archivos_ingestados a ON a.id = l.archivo_id"
                        + " WHERE a.archivo_padre_id = ?",
                BigDecimal.class,
                escenario.zip());
        assertThat(comisiones).isEqualByComparingTo(deLasLiquidaciones);
        assertThat(jdbc.queryForObject("SELECT resultados->'avisos' FROM corridas WHERE id = ?", String.class, corrida))
                .as("solo el rechazado, que Diners no paga, incumple DIN-14: se cuenta y no abre otro error (AP-409)")
                .contains("1 vales no cumplen las fórmulas del pack (DIN-14)");
        assertThat(contar(
                        "SELECT count(*) FROM errores_conciliacion WHERE corrida_id = ? AND motivo = 'FORMULA_INCUMPLIDA'",
                        corrida))
                .isZero();
    }

    @Test
    @DisplayName("CP-015-01-2 La corrida normaliza los tres Excel: vouchers, liquidaciones y marca por archivo")
    void normalizacion() throws IOException {
        Escenario escenario = escenario();

        conciliar(escenario);

        assertThat(contar(
                        "SELECT count(*) FROM transacciones_canonicas t JOIN archivos_ingestados a"
                                + " ON a.id = t.archivo_id WHERE a.archivo_padre_id = ? AND t.voucher IS NOT NULL"
                                + " AND t.lote IS NOT NULL AND t.autorizacion IS NOT NULL",
                        escenario.zip()))
                .isEqualTo(VALES);
        assertThat(contar(
                        "SELECT count(*) FROM liquidaciones l JOIN archivos_ingestados a ON a.id = l.archivo_id"
                                + " WHERE a.archivo_padre_id = ? AND l.total_bruto = (SELECT sum(t.valor_bruto)"
                                + " FROM transacciones_canonicas t WHERE t.liquidacion_id = l.id)",
                        escenario.zip()))
                .as("cada liquidación suma sus vouchers (CP-016-01-2)")
                .isEqualTo(LIQUIDACIONES);
        assertThat(contar(
                        "SELECT count(*) FROM liquidaciones l JOIN archivos_ingestados a ON a.id = l.archivo_id"
                                + " WHERE a.archivo_padre_id = ? AND l.fecha_pago_teorica = ?::date",
                        escenario.zip(),
                        GeneradorDeSinteticos.fechaDePago(escenario.fechaCorte())
                                .toString()))
                .as("cada liquidación guarda la fecha de pago de su registro de inicio (AP-285)")
                .isEqualTo(LIQUIDACIONES);
        assertThat(contarPor(
                        "SELECT coalesce(t.marca, 'SIN_MARCA'), count(*) FROM transacciones_canonicas t"
                                + " JOIN archivos_ingestados a ON a.id = t.archivo_id WHERE a.archivo_padre_id = ?"
                                + " GROUP BY 1",
                        escenario.zip()))
                .as("todo DC es DINERS, también lo de Discover que trae (AP-361)")
                .isEqualTo(Map.of("VISA", 5, "MASTERCARD", 4, "DINERS", 10));
        assertThat(contar(
                        "SELECT count(*) FROM transacciones_canonicas t JOIN archivos_ingestados a"
                                + " ON a.id = t.archivo_id WHERE a.archivo_padre_id = ? AND (t.raw -> 'EUFKXT') IS NOT NULL",
                        escenario.zip()))
                .as("el registro original no lleva el nombre del titular (AP-188, decisión 3)")
                .isZero();
        assertThat(contar(
                        "SELECT count(*) FROM transacciones_canonicas t JOIN archivos_ingestados a"
                                + " ON a.id = t.archivo_id WHERE a.archivo_padre_id = ? AND t.es_rechazo",
                        escenario.zip()))
                .as("el rechazo lo marca la condición del pack al normalizar (AP-191, decisión 2)")
                .isOne();
    }

    @Test
    @DisplayName(
            "RNF-050 Repetir los pasos de una corrida con cruces de los dos niveles no duplica ni cambia nada (CP-019-02-8)")
    void pasosRepetiblesConPropuestas() throws IOException {
        Escenario escenario = escenario();
        escenarios().cargarReporteConNovedadesDeCaja(escenario);
        long corrida = conciliar(escenario);
        int cruces = contar("SELECT count(*) FROM matches WHERE corrida_id = ?", corrida);
        int errores = contar("SELECT count(*) FROM errores_conciliacion WHERE corrida_id = ?", corrida);

        pasos.cruzar(corrida);
        pasos.clasificar(corrida);

        assertThat(contar("SELECT count(*) FROM matches WHERE corrida_id = ?", corrida))
                .isEqualTo(cruces);
        assertThat(contar("SELECT count(*) FROM errores_conciliacion WHERE corrida_id = ?", corrida))
                .isEqualTo(errores);
        assertThat(estadosDeLosVales(escenario)).isEqualTo(ESTADOS_CON_NOVEDADES);
    }

    @Test
    @DisplayName("RNF-050 Repetir los pasos de una corrida no duplica cruces, errores ni cálculos")
    void pasosRepetibles() throws IOException {
        Escenario escenario = escenario();
        long corrida = conciliar(escenario);
        long preparacion = preparacionDe(corrida);
        int cruces = contar("SELECT count(*) FROM matches WHERE corrida_id = ?", corrida);
        int errores = contar("SELECT count(*) FROM errores_conciliacion WHERE corte_id = ?", escenario.corteId());
        int calculos = contar("SELECT count(*) FROM calculos WHERE corrida_id = ?", preparacion);

        pasos.normalizar(preparacion);
        pasos.separarRechazos(preparacion);
        pasos.calcular(preparacion);
        pasos.cruzar(corrida);
        pasos.clasificar(corrida);

        assertThat(contar("SELECT count(*) FROM matches WHERE corrida_id = ?", corrida))
                .isEqualTo(cruces);
        assertThat(contar("SELECT count(*) FROM errores_conciliacion WHERE corte_id = ?", escenario.corteId()))
                .isEqualTo(errores);
        assertThat(contar("SELECT count(*) FROM calculos WHERE corrida_id = ?", preparacion))
                .isEqualTo(calculos);
        assertThat(estadosDeLosVales(escenario)).isEqualTo(ESTADOS_ESPERADOS);
    }

    @Test
    @DisplayName(
            "CP-019-04-1 Con una corrida en ejecución del banco y corte, otra se rechaza; tras un reinicio, se retoma"
                    + " con el mismo resultado (CP-026-03-1)")
    void enCursoEInterrumpida() throws IOException {
        Escenario escenario = escenario();
        long interrumpida = corridaEnEjecucion(escenario);
        pasos.preparar(interrumpida, -interrumpida);
        pasos.normalizar(interrumpida);
        pasos.separarRechazos(interrumpida);

        assertThatThrownBy(() -> corridas.lanzar(DINERS, escenario.corteId(), Etapa.PREPARAR, usuarios.idDelSistema()))
                .isInstanceOf(CorridaEnCurso.class);

        assertThat(corridas.marcarInterrumpidas()).isPositive();
        assertThat(estado(interrumpida)).isEqualTo("FALLIDA");
        assertThat(jdbc.queryForList(
                        "SELECT DISTINCT estado FROM archivos_ingestados WHERE archivo_padre_id = ?",
                        String.class,
                        escenario.zip()))
                .containsExactly("ERROR_PROCESO");

        long retomada = conciliar(escenario);

        assertThat(estado(retomada)).isEqualTo("COMPLETADA");
        assertThat(estadosDeLosVales(escenario)).isEqualTo(ESTADOS_ESPERADOS);
        assertThat(jdbc.queryForObject(
                        "SELECT (resultados->>'cuadra_conteo')::boolean AND (resultados->>'cuadra_monto')::boolean"
                                + " FROM corridas WHERE id = ?",
                        Boolean.class,
                        retomada))
                .isTrue();
    }

    /** Una preparación que quedó en ejecución, como si la aplicación se hubiera caído al normalizar (AP-293). */
    private long corridaEnEjecucion(Escenario escenario) {
        PackDesplegado pack = packs.packDe(DINERS).orElseThrow();
        Long corrida = jdbc.queryForObject(
                "INSERT INTO corridas (banco_id, bank_pack_id, pack_version, git_commit, pack_hash, schema_version,"
                        + " corte_id, tipo, estado, created_by)"
                        + " SELECT banco_id, ?, ?, ?, ?, ?, id, 'PREPARACION', 'EN_EJECUCION', ?"
                        + " FROM cortes WHERE id = ? RETURNING id",
                Long.class,
                pack.bankPackId(),
                pack.pack().ref().packVersion(),
                pack.pack().ref().gitCommit(),
                pack.pack().ref().packHash(),
                pack.pack().ref().schemaVersion(),
                usuarios.idDelSistema(),
                escenario.corteId());
        for (long hijo : jdbc.queryForList(
                "SELECT id FROM archivos_ingestados WHERE archivo_padre_id = ? AND estado = 'VALIDADO'",
                Long.class,
                escenario.zip())) {
            jdbc.update("INSERT INTO corrida_archivos (corrida_id, archivo_id) VALUES (?, ?)", corrida, hijo);
        }
        return corrida;
    }

    @Test
    @DisplayName("AP-191 Sin liquidaciones por preparar, o con un banco que no existe, la corrida no se lanza")
    void lanzamientosNoValidos() throws IOException {
        Escenario escenario = escenario();
        conciliar(escenario);

        assertThatThrownBy(() -> corridas.lanzar(DINERS, escenario.corteId(), Etapa.PREPARAR, usuarios.idDelSistema()))
                .isInstanceOf(LanzamientoNoValido.class)
                .hasMessageContaining("no tiene liquidaciones validadas por preparar");
        assertThatThrownBy(() -> corridas.lanzar("inexistente", escenario.corteId(), usuarios.idDelSistema()))
                .isInstanceOf(LanzamientoNoValido.class)
                .hasMessageContaining("no está en el catálogo");
    }

    @Test
    @DisplayName(
            "CP-019-01-9 La conciliación pide el corte preparado y solo cruza los vales de liquidaciones que el banco"
                    + " pagó; cuando paga el resto, otra conciliación cruza solo esos y no toca lo ya conciliado (AP-293)")
    void soloLoQueElBancoPago() throws IOException {
        Escenario escenario = escenario();
        long corteId = escenario.corteId();
        assertThatThrownBy(() -> corridas.lanzar(DINERS, corteId, Etapa.CONCILIAR, usuarios.idDelSistema()))
                .isInstanceOfSatisfying(
                        LanzamientoNoValido.class,
                        error -> assertThat(error.motivo()).isEqualTo(LanzamientoNoValido.Motivo.CORTE_SIN_PREPARAR));
        escenarios().prepararElCorte(escenario);
        // La liquidación con más vales se queda sin pagar; el resto, pagado
        long sinPagar = jdbc.queryForObject(
                "SELECT l.id FROM liquidaciones l WHERE l.corte_id = ? ORDER BY (SELECT count(*) FROM"
                        + " transacciones_canonicas t WHERE t.liquidacion_id = l.id AND t.estado = 'NORMALIZADA')"
                        + " DESC, l.id LIMIT 1",
                Long.class,
                corteId);
        String suyos =
                "SELECT count(*) FROM transacciones_canonicas WHERE liquidacion_id = ? AND estado = 'NORMALIZADA'";
        int esperando = contar(suyos, sinPagar);
        assertThat(esperando).isPositive();
        jdbc.update(
                "UPDATE liquidaciones SET estado = 'CONCILIADA_BANCO',"
                        + " fecha_pago_real = coalesce(fecha_pago_real, fecha_pago_teorica, fecha_corte)"
                        + " WHERE corte_id = ? AND id <> ? AND estado = 'ABIERTA'",
                corteId,
                sinPagar);

        long primera = escenarios().conciliarConLasCuentasPorCobrar(corteId);

        assertThat(estado(primera)).isEqualTo("COMPLETADA");
        assertThat(contar(suyos, sinPagar))
                .as("los vales de la liquidación sin pagar siguen esperando al banco")
                .isEqualTo(esperando);
        assertThat(jdbc.queryForMap(
                        "SELECT (resultados->'conteos'->>'esperando_banco')::int AS esperando,"
                                + " (resultados->>'cuadra_conteo')::boolean AS cuadra_conteo,"
                                + " (resultados->>'cuadra_monto')::boolean AS cuadra_monto"
                                + " FROM corridas WHERE id = ?",
                        primera))
                .containsEntry("esperando", esperando)
                .containsEntry("cuadra_conteo", true)
                .containsEntry("cuadra_monto", true);
        int crucesDeLaPrimera = contar("SELECT count(*) FROM matches WHERE corrida_id = ?", primera);

        escenarios().darPorPagadas(corteId);
        long segunda = escenarios().conciliarConLasCuentasPorCobrar(corteId);

        assertThat(estado(segunda)).isEqualTo("COMPLETADA");
        assertThat(contar("SELECT count(*) FROM matches WHERE corrida_id = ?", primera))
                .as("lo que cruzó la primera no se toca")
                .isEqualTo(crucesDeLaPrimera);
        assertThat(contar(
                        "SELECT count(*) FROM matches m JOIN transacciones_canonicas t ON t.id = m.transaccion_id"
                                + " WHERE m.corrida_id = ? AND t.liquidacion_id <> ?",
                        segunda,
                        sinPagar))
                .as("la segunda solo cruza los vales que el banco acaba de pagar")
                .isZero();
        assertThat(contar(suyos, sinPagar)).isZero();
        assertThat(estadosDeLosVales(escenario))
                .as("en dos conciliaciones, lo mismo que en una")
                .isEqualTo(ESTADOS_ESPERADOS);
    }

    @Test
    @DisplayName(
            "CP-036-01-6 El vale que no cumple DIN-14 va a la bandeja en la preparación con su motivo; sigue sumando"
                    + " en lo que paga el banco, no cruza con AX y no se reprocesa (AP-293, D-P2 a)")
    void valeQueNoCumpleLasFormulas() throws IOException {
        Escenario escenario = escenarios().prepararConUnValeQueNoCumpleLasFormulas(salida);
        long corteId = escenario.corteId();

        long preparacion = escenarios().prepararElCorte(escenario);

        assertThat(estado(preparacion)).isEqualTo("COMPLETADA");
        Map<String, Object> error = jdbc.queryForMap(
                "SELECT e.transaccion_id AS vale, e.corrida_id AS corrida, e.detalle, t.voucher, t.estado,"
                        + " t.liquidacion_id AS liquidacion FROM errores_conciliacion e"
                        + " JOIN transacciones_canonicas t ON t.id = e.transaccion_id"
                        + " WHERE e.corte_id = ? AND e.motivo = 'FORMULA_INCUMPLIDA' AND e.estado = 'ABIERTO'",
                corteId);
        long vale = ((Number) error.get("vale")).longValue();
        assertThat(((Number) error.get("corrida")).longValue()).isEqualTo(preparacion);
        assertThat(error).containsEntry("estado", "NO_CUADRADA");
        assertThat(Long.parseLong((String) error.get("voucher")))
                .isEqualTo(Long.parseLong(GeneradorDeSinteticos.voucherQueNoCumpleLasFormulas(
                        escenario.fechaCorte(), escenario.semilla())));
        assertThat((String) error.get("detalle")).contains("«total-vale»");
        assertThat(jdbc.queryForMap(
                        "SELECT (resultados->'conteos'->>'esperando_banco')::int AS esperando,"
                                + " (resultados->'conteos'->>'errores_abiertos')::int AS errores,"
                                + " (resultados->'conteos'->>'rechazadas')::int AS rechazadas,"
                                + " (resultados->>'cuadra_conteo')::boolean AND (resultados->>'cuadra_monto')::boolean"
                                + " AS cuadra, resultados->>'avisos' AS avisos FROM corridas WHERE id = ?",
                        preparacion))
                .containsEntry("esperando", VALES - 2)
                .containsEntry("errores", 1)
                .containsEntry("rechazadas", 1)
                .containsEntry("cuadra", true)
                .hasEntrySatisfying(
                        "avisos",
                        avisos -> assertThat((String) avisos)
                                .as("este y el rechazado, que Diners no paga (AP-409)")
                                .contains("2 vales no cumplen las fórmulas del pack (DIN-14)"));
        long liquidacion = ((Number) error.get("liquidacion")).longValue();
        String numero = jdbc.queryForObject(
                "SELECT numero_liquidacion FROM liquidaciones WHERE id = ?", String.class, liquidacion);
        assertThat(estadoDeCuenta.vista(corteId).orElseThrow().liquidaciones().stream()
                        .filter(linea -> linea.liquidacionId() == liquidacion)
                        .findFirst()
                        .orElseThrow()
                        .valorEsperado()
                        .toString())
                .as("su liquidación espera del banco lo mismo, con ese vale")
                .isEqualTo(
                        GeneradorDeSinteticos.valorDepositadoPorLiquidacion(escenario.fechaCorte(), escenario.semilla())
                                .get(numero)
                                .toPlainString());

        escenarios().darPorPagadas(corteId);
        long conciliacion = escenarios().conciliarConLasCuentasPorCobrar(corteId);

        assertThat(estado(conciliacion)).isEqualTo("COMPLETADA");
        assertThat(contar("SELECT count(*) FROM matches WHERE transaccion_id = ?", vale))
                .as("no cruza con AX aunque su cuenta por cobrar esté")
                .isZero();
        assertThat(estadosDeLosVales(escenario)).isEqualTo(Map.of("CONCILIADA", 13, "NO_CUADRADA", 5, "RECHAZADA", 1));
        assertThat(motivosAbiertos(conciliacion)).containsEntry("FORMULA_INCUMPLIDA", 1);
        assertThat(errores.reprocesables(corteId))
                .extracting(ErrorConciliacionService.ErrorDeReproceso::voucherId)
                .isNotEmpty()
                .doesNotContain(vale);
    }
}
