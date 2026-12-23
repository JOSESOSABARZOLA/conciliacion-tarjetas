package com.veris.conciliacion.api.integracion.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.veris.conciliacion.api.integracion.BaseDeDatosDePrueba;
import com.veris.conciliacion.api.integracion.ConfiguracionDePrueba;
import com.veris.conciliacion.api.integracion.corrida.EscenarioDeConciliacion;
import com.veris.conciliacion.api.integracion.corrida.EscenarioDeConciliacion.Escenario;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaService;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaService;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioService;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.batch.core.job.JobInstance;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.infrastructure.item.ExecutionContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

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
// Sin el volcado de MockMvc: lo escribe tras cada petición recorriendo las cabeceras, y en una descarga
// (StreamingResponseBody) el hilo que escribe el archivo aún las completa: ConcurrentModificationException (AP-524)
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@DisplayName("Corte y corridas (SCR-006, HU-024, HU-026)")
class CorteYCorridasTest {

    @DynamicPropertySource
    static void baseDeDatos(DynamicPropertyRegistry registro) {
        BaseDeDatosDePrueba.registrar(registro);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private UsuarioService usuarios;

    @Autowired
    private UsuarioQueryService usuariosConsulta;

    @Autowired
    private IngestaService ingesta;

    @Autowired
    private CorridaService corridas;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private JobRepository trabajos;

    @TempDir
    private Path salida;

    @Test
    @DisplayName(
            "CP-024-01-3 El corte muestra sus liquidaciones, lo que falta para cerrarlo y su historial de corridas,"
                    + " con el resultado de cada una")
    void corte() throws Exception {
        EscenarioDeConciliacion escenarios = new EscenarioDeConciliacion(ingesta, corridas, usuariosConsulta, jdbc);
        Escenario escenario = escenarios.preparar(salida);
        long corrida = escenarios.conciliar(escenario);
        int liquidaciones = jdbc.queryForObject(
                "SELECT count(*) FROM liquidaciones WHERE corte_id = ?", Integer.class, escenario.corteId());
        int abiertos = jdbc.queryForObject(
                "SELECT count(*) FROM errores_conciliacion WHERE corte_id = ?"
                        + " AND estado NOT IN ('RESUELTO_MATCH','RESUELTO_SOBRANTE','DESCARTADO')",
                Integer.class,
                escenario.corteId());

        String cuerpo = mvc.perform(
                        get("/api/v1/cortes/" + escenario.corteId()).with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("ABIERTO"))
                .andExpect(jsonPath("$.transitoria").isEmpty())
                .andExpect(jsonPath("$.numeroDiarioAx").isArray())
                .andExpect(jsonPath("$.liquidaciones.length()").value(liquidaciones))
                .andExpect(jsonPath("$.checklistCierre.erroresAbiertos").value(abiertos))
                .andExpect(jsonPath("$.checklistCierre.exportacionesContabilizadas")
                        .value(false))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(liquidaciones).isPositive();
        List<Map<String, Object>> historial = JsonPath.read(cuerpo, "$.corridas");
        assertThat(historial)
                .first()
                .satisfies(ultima -> assertThat(ultima)
                        .containsEntry("id", (int) corrida)
                        .containsEntry("tipo", "CONCILIACION")
                        .containsEntry("estado", "COMPLETADA")
                        .containsEntry("cuadra", true)
                        .containsEntry("pctCruce", "73.68"));
    }

    @Test
    @DisplayName("CP-024-01-13 El corte, la lista de cortes y el tablero llevan la fecha del vale más antiguo y la del"
            + " más reciente tal como constan en los archivos, sin calcular ninguna; el periodo del corte no cambia"
            + " (AP-442)")
    void fechasDeLosVales() throws Exception {
        EscenarioDeConciliacion escenarios = new EscenarioDeConciliacion(ingesta, corridas, usuariosConsulta, jdbc);
        Escenario escenario = escenarios.preparar(salida);
        long corte = escenario.corteId();
        mvc.perform(get("/api/v1/cortes/" + corte).with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valesDesde").value(nullValue()))
                .andExpect(jsonPath("$.valesHasta").value(nullValue()));
        // Los vales se guardan al preparar el corte: antes no hay fechas de vales que mostrar, y no se inventan
        escenarios.prepararElCorte(escenario);
        Map<String, Object> deLosVales = jdbc.queryForMap(
                "SELECT min(fecha_transaccion)::text AS desde, max(fecha_transaccion)::text AS hasta"
                        + " FROM transacciones_canonicas WHERE corte_id = ? AND estado <> 'ANULADA'",
                corte);
        Map<String, Object> periodo = jdbc.queryForMap(
                "SELECT banco_id, fecha_desde::text AS desde, fecha_hasta::text AS hasta FROM cortes WHERE id = ?",
                corte);
        String desde = (String) deLosVales.get("desde");
        String hasta = (String) deLosVales.get("hasta");
        assertThat(desde).isNotNull();
        assertThat(hasta).isNotNull();

        mvc.perform(get("/api/v1/cortes/" + corte).with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valesDesde").value(desde))
                .andExpect(jsonPath("$.valesHasta").value(hasta))
                .andExpect(jsonPath("$.fechaDesde").value(periodo.get("desde")))
                .andExpect(jsonPath("$.fechaHasta").value(periodo.get("hasta")));

        String lista = mvc.perform(get("/api/v1/cortes")
                        .param("bancoId", String.valueOf(periodo.get("banco_id")))
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(JsonPath.<List<String>>read(lista, "$[?(@.corteId == " + corte + ")].valesDesde"))
                .containsExactly(desde);
        assertThat(JsonPath.<List<String>>read(lista, "$[?(@.corteId == " + corte + ")].valesHasta"))
                .containsExactly(hasta);

        String tablero = mvc.perform(get("/api/v1/dashboard")
                        .param("semana", (String) periodo.get("desde"))
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(JsonPath.<List<String>>read(tablero, "$.tarjetas[?(@.corteId == " + corte + ")].valesDesde"))
                .containsExactly(desde);
        assertThat(JsonPath.<List<String>>read(tablero, "$.tarjetas[?(@.corteId == " + corte + ")].valesHasta"))
                .containsExactly(hasta);
    }

    @Test
    @DisplayName("CP-024-01-11 Lo que falta para cerrar el corte está al día: confirmar un cruce débil y declarar un"
            + " sobrante bajan los débiles y suben los sobrantes sin otra corrida (AP-327)")
    void loQueFaltaEstaAlDia() throws Exception {
        EscenarioDeConciliacion escenarios = new EscenarioDeConciliacion(ingesta, corridas, usuariosConsulta, jdbc);
        Escenario escenario = escenarios.preparar(salida);
        escenarios.cargarReporteConNovedadesDeCaja(escenario);
        escenarios.conciliar(escenario);
        long debiles = contarVales(escenario, "PROPUESTA_DEBIL");
        assertThat(debiles).as("el escenario deja cruces débiles por confirmar").isPositive();
        long match = jdbc.queryForObject(
                "SELECT min(m.id) FROM matches m JOIN transacciones_canonicas t ON t.id = m.transaccion_id"
                        + " WHERE t.corte_id = ? AND m.estado = 'PROPUESTO'",
                Long.class,
                escenario.corteId());
        Long error = jdbc.queryForObject(
                "SELECT min(id) FROM errores_conciliacion WHERE corte_id = ? AND motivo = 'SIN_REGISTRO'",
                Long.class,
                escenario.corteId());
        assertThat(error)
                .as("el escenario deja un vale sin registro para declararlo sobrante")
                .isNotNull();
        detalle(escenario)
                .andExpect(jsonPath("$.checklistCierre.debilesPendientes").value(debiles))
                .andExpect(jsonPath("$.checklistCierre.sobrantesSinExportar").value(0));

        mvc.perform(post("/api/v1/matches/" + match + "/confirmar")
                        .with(UsuariosDePrueba.sesion(usuarios, "ANALISTA"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/errores/acciones")
                        .with(UsuariosDePrueba.sesion(usuarios, "ANALISTA"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"errorIds\":[" + error + "],\"accion\":\"DERIVAR_SOBRANTE\",\"parametros\":{}}"))
                .andExpect(status().isOk());

        detalle(escenario)
                .andExpect(jsonPath("$.checklistCierre.debilesPendientes").value(debiles - 1))
                .andExpect(jsonPath("$.checklistCierre.sobrantesSinExportar").value(1));
    }

    @Test
    @DisplayName(
            "CP-024-01-12 Los errores abiertos del corte están al día, en conteo y en importe, con el criterio de la"
                    + " bandeja: resolver uno los baja sin otra corrida, y la corrida conserva los suyos (AP-375)")
    void erroresAbiertosAlDia() throws Exception {
        EscenarioDeConciliacion escenarios = new EscenarioDeConciliacion(ingesta, corridas, usuariosConsulta, jdbc);
        Escenario escenario = escenarios.preparar(salida);
        escenarios.cargarReporteConNovedadesDeCaja(escenario);
        long corrida = escenarios.conciliar(escenario);
        long abiertos = erroresAbiertos(escenario);
        assertThat(abiertos).as("el escenario deja errores abiertos").isGreaterThan(1);
        Long error = jdbc.queryForObject(
                "SELECT min(id) FROM errores_conciliacion WHERE corte_id = ? AND motivo = 'SIN_REGISTRO'",
                Long.class,
                escenario.corteId());
        assertThat(error).as("el escenario deja un vale sin registro").isNotNull();
        String delVale = jdbc.queryForObject(
                "SELECT t.valor_bruto::text FROM errores_conciliacion e"
                        + " JOIN transacciones_canonicas t ON t.id = e.transaccion_id WHERE e.id = ?",
                String.class,
                error);
        String deLaCorrida = jdbc.queryForObject(
                "SELECT resultados -> 'montos' ->> 'errores_abiertos' FROM corridas WHERE id = ?",
                String.class,
                corrida);

        detalle(escenario)
                .andExpect(jsonPath("$.checklistCierre.erroresAbiertos").value(abiertos))
                .andExpect(jsonPath("$.checklistCierre.montoErroresAbiertos").value(montoAbierto(escenario)))
                .andExpect(jsonPath("$.checklistCierre.montoErroresAbiertos").value(totalDeLaBandeja(escenario)));

        mvc.perform(post("/api/v1/errores/acciones")
                        .with(UsuariosDePrueba.sesion(usuarios, "ANALISTA"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"errorIds\":[" + error + "],\"accion\":\"DERIVAR_SOBRANTE\",\"parametros\":{}}"))
                .andExpect(status().isOk());

        String despues = montoAbierto(escenario);
        detalle(escenario)
                .andExpect(jsonPath("$.checklistCierre.erroresAbiertos").value(abiertos - 1))
                .andExpect(jsonPath("$.checklistCierre.montoErroresAbiertos").value(despues))
                .andExpect(jsonPath("$.checklistCierre.montoErroresAbiertos").value(totalDeLaBandeja(escenario)));
        assertThat(new BigDecimal(despues).add(new BigDecimal(delVale)))
                .as("baja exactamente el valor del vale resuelto")
                .isEqualByComparingTo(montoAbiertoAntes(escenario, error));
        assertThat(jdbc.queryForObject(
                        "SELECT resultados -> 'montos' ->> 'errores_abiertos' FROM corridas WHERE id = ?",
                        String.class,
                        corrida))
                .as("la corrida conserva lo que dejó al terminar")
                .isEqualTo(deLaCorrida);
    }

    private long erroresAbiertos(Escenario escenario) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM errores_conciliacion WHERE corte_id = ?"
                        + " AND estado NOT IN ('RESUELTO_MATCH','RESUELTO_SOBRANTE','DESCARTADO')",
                Long.class,
                escenario.corteId());
    }

    /** La suma, en la base, del valor de los vales de los errores abiertos, con escala 2. */
    private String montoAbierto(Escenario escenario) {
        return jdbc.queryForObject(
                "SELECT round(coalesce(sum(t.valor_bruto), 0), 2)::text FROM errores_conciliacion e"
                        + " JOIN transacciones_canonicas t ON t.id = e.transaccion_id WHERE e.corte_id = ?"
                        + " AND e.estado NOT IN ('RESUELTO_MATCH','RESUELTO_SOBRANTE','DESCARTADO')",
                String.class,
                escenario.corteId());
    }

    /** Lo mismo que {@link #montoAbierto}, contando además el error ya resuelto: lo que había antes de resolverlo. */
    private BigDecimal montoAbiertoAntes(Escenario escenario, long resuelto) {
        return jdbc.queryForObject(
                "SELECT coalesce(sum(t.valor_bruto), 0) FROM errores_conciliacion e"
                        + " JOIN transacciones_canonicas t ON t.id = e.transaccion_id WHERE e.corte_id = ?"
                        + " AND (e.estado NOT IN ('RESUELTO_MATCH','RESUELTO_SOBRANTE','DESCARTADO') OR e.id = ?)",
                BigDecimal.class,
                escenario.corteId(),
                resuelto);
    }

    /** La suma de los importes por motivo del resumen de la bandeja. */
    private String totalDeLaBandeja(Escenario escenario) throws Exception {
        String cuerpo = mvc.perform(get("/api/v1/cortes/" + escenario.corteId() + "/errores/resumen")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        List<String> montos = JsonPath.read(cuerpo, "$.porMotivo[*].monto");
        return montos.stream()
                .map(BigDecimal::new)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.UNNECESSARY)
                .toPlainString();
    }

    private ResultActions detalle(Escenario escenario) throws Exception {
        return mvc.perform(
                        get("/api/v1/cortes/" + escenario.corteId()).with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk());
    }

    private long contarVales(Escenario escenario, String estado) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM transacciones_canonicas WHERE corte_id = ? AND estado = ?",
                Long.class,
                escenario.corteId(),
                estado);
    }

    @Test
    @DisplayName("CP-024-01-4 La corrida publica los términos de la ecuación en importe y su porcentaje de cruce, y la"
            + " lista de corridas la encuentra por su corte, junto con su preparación (AP-293)")
    void corridaYLista() throws Exception {
        EscenarioDeConciliacion escenarios = new EscenarioDeConciliacion(ingesta, corridas, usuariosConsulta, jdbc);
        Escenario escenario = escenarios.preparar(salida);
        long corrida = escenarios.conciliar(escenario);
        String conciliadas = jdbc.queryForObject(
                "SELECT resultados -> 'montos' ->> 'conciliadas' FROM corridas WHERE id = ?", String.class, corrida);

        mvc.perform(get("/api/v1/corridas/" + corrida).with(UsuariosDePrueba.sesion(usuarios, "ANALISTA")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.montos.conciliadas").value(conciliadas))
                .andExpect(jsonPath("$.montos.rechazadas").isString())
                .andExpect(jsonPath("$.pctCruce").value("73.68"));
        mvc.perform(get("/api/v1/corridas")
                        .param("corteId", Long.toString(escenario.corteId()))
                        .with(UsuariosDePrueba.sesion(usuarios, "ANALISTA")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].id").value(corrida))
                .andExpect(jsonPath("$.content[0].tipo").value("CONCILIACION"))
                .andExpect(jsonPath("$.content[0].cuadra").value(true))
                .andExpect(jsonPath("$.content[1].tipo").value("PREPARACION"));
    }

    @Test
    @DisplayName("CP-019-01-8 OPA-013 con la etapa PREPARAR lanza la preparación, que publica los vales que esperan al"
            + " banco; una etapa desconocida es una petición inválida (AP-293)")
    void preparacionPorLaApi() throws Exception {
        EscenarioDeConciliacion escenarios = new EscenarioDeConciliacion(ingesta, corridas, usuariosConsulta, jdbc);
        Escenario escenario = escenarios.preparar(salida);
        long diners = jdbc.queryForObject("SELECT id FROM bancos WHERE codigo = 'diners'", Long.class);
        var analista = UsuariosDePrueba.sesion(usuarios, "ANALISTA");

        mvc.perform(post("/api/v1/corridas")
                        .with(analista)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bancoId\": " + diners + ", \"corteId\": " + escenario.corteId()
                                + ", \"etapa\": \"OTRA\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("PETICION_INVALIDA"));
        String lanzada = mvc.perform(post("/api/v1/corridas")
                        .with(analista)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bancoId\": " + diners + ", \"corteId\": " + escenario.corteId()
                                + ", \"etapa\": \"PREPARAR\"}"))
                .andExpect(status().isAccepted())
                // Con hilos libres no queda en cola (AP-391)
                .andExpect(jsonPath("$.enCola").value(false))
                .andExpect(jsonPath("$.posicionEnCola").isEmpty())
                .andReturn()
                .getResponse()
                .getContentAsString();
        long corrida = ((Number) JsonPath.read(lanzada, "$.corridaId")).longValue();
        escenarios.esperar(corrida);

        mvc.perform(get("/api/v1/corridas/" + corrida).with(analista))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tipo").value("PREPARACION"))
                .andExpect(jsonPath("$.estado").value("COMPLETADA"))
                .andExpect(jsonPath("$.resultados.esperandoBanco").value(18))
                .andExpect(jsonPath("$.resultados.conciliadas").value(0))
                .andExpect(jsonPath("$.resultados.rechazadas").value(1))
                .andExpect(jsonPath("$.resultados.ecuacionOk").value(true))
                .andExpect(jsonPath("$.montos.esperandoBanco").isString())
                .andExpect(jsonPath("$.pctCruce").value("0.00"));
    }

    @Test
    @DisplayName("CP-026-01-1 El avance de una corrida terminada está en su último paso al 100 %, sin estimación ni"
            + " error, y cada paso anotó cuántos elementos procesó de cuántos")
    void avanceDeUnaCorridaTerminada() throws Exception {
        EscenarioDeConciliacion escenarios = new EscenarioDeConciliacion(ingesta, corridas, usuariosConsulta, jdbc);
        long corrida = escenarios.conciliar(escenarios.preparar(salida));

        mvc.perform(get("/api/v1/corridas/" + corrida + "/progreso").with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.corridaId").value(corrida))
                .andExpect(jsonPath("$.estado").value("COMPLETADA"))
                .andExpect(jsonPath("$.paso").value("CONTROLAR"))
                .andExpect(jsonPath("$.pasoEtiqueta").value("Controlar el cuadre"))
                .andExpect(jsonPath("$.procesados").value(1))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.enCola").value(false))
                .andExpect(jsonPath("$.posicionEnCola").isEmpty())
                .andExpect(jsonPath("$.corriendo").isEmpty())
                .andExpect(jsonPath("$.porcentaje").value(100))
                .andExpect(jsonPath("$.etaSegundos").isEmpty())
                .andExpect(jsonPath("$.iniciadaAt").isString())
                .andExpect(jsonPath("$.actualizadoAt").isString())
                .andExpect(jsonPath("$.error").isEmpty());

        // La preparación normaliza y calcula; la conciliación cruza (AP-293)
        long preparacion = jdbc.queryForObject(
                "SELECT max(id) FROM corridas WHERE tipo = 'PREPARACION' AND corte_id ="
                        + " (SELECT corte_id FROM corridas WHERE id = ?)",
                Long.class,
                corrida);
        for (Map.Entry<Long, List<String>> pasos : Map.of(
                        preparacion, List.of("NORMALIZAR", "CALCULAR"), corrida, List.of("CRUZAR"))
                .entrySet()) {
            JobInstance instancia = trabajos.getJobInstance(jdbc.queryForObject(
                    "SELECT job_instance_id FROM corridas WHERE id = ?", Long.class, pasos.getKey()));
            for (String paso : pasos.getValue()) {
                ExecutionContext avance =
                        trabajos.getLastStepExecution(instancia, paso).getExecutionContext();
                assertThat(avance.getInt("avance.total")).as(paso).isPositive();
                assertThat(avance.getInt("avance.procesados")).as(paso).isEqualTo(avance.getInt("avance.total"));
            }
        }
    }

    @Test
    @DisplayName("CP-026-01-2 Una corrida que aún no empezó su job está en el primer paso al 0 %; si falla, su avance"
            + " dice por qué")
    void avanceSinJobYFallida() throws Exception {
        EscenarioDeConciliacion escenarios = new EscenarioDeConciliacion(ingesta, corridas, usuariosConsulta, jdbc);
        long terminada = escenarios.conciliar(escenarios.preparar(salida));
        Long sinJob = jdbc.queryForObject(
                "INSERT INTO corridas (banco_id, bank_pack_id, pack_version, git_commit, pack_hash, schema_version,"
                        + " carga_reporte_id, corte_id, tipo, estado, created_by)"
                        + " SELECT banco_id, bank_pack_id, pack_version, git_commit, pack_hash, schema_version,"
                        + " carga_reporte_id, corte_id, 'CONCILIACION', 'EN_EJECUCION', created_by"
                        + " FROM corridas WHERE id = ? RETURNING id",
                Long.class,
                terminada);

        mvc.perform(get("/api/v1/corridas/" + sinJob + "/progreso").with(UsuariosDePrueba.sesion(usuarios, "ANALISTA")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("EN_EJECUCION"))
                .andExpect(jsonPath("$.paso").value("PREPARAR"))
                .andExpect(jsonPath("$.pasoEtiqueta").value("Preparar los insumos"))
                .andExpect(jsonPath("$.procesados").value(0))
                .andExpect(jsonPath("$.porcentaje").value(0))
                .andExpect(jsonPath("$.etaSegundos").isEmpty())
                .andExpect(jsonPath("$.error").isEmpty());

        corridas.fallar(sinJob, "Falló un paso del job: prueba");

        mvc.perform(get("/api/v1/corridas/" + sinJob + "/progreso").with(UsuariosDePrueba.sesion(usuarios, "ANALISTA")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("FALLIDA"))
                .andExpect(jsonPath("$.porcentaje").value(0))
                .andExpect(jsonPath("$.error").value("Falló un paso del job: prueba"));
        mvc.perform(get("/api/v1/corridas/999999999/progreso").with(UsuariosDePrueba.sesion(usuarios, "ANALISTA")))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("CP-051-02-1 El detalle voucher a voucher del corte pagina en el servidor, filtra por estado, busca"
            + " por voucher, lote o autorización y trae la comisión calculada")
    void transacciones() throws Exception {
        EscenarioDeConciliacion escenarios = new EscenarioDeConciliacion(ingesta, corridas, usuariosConsulta, jdbc);
        Escenario escenario = escenarios.preparar(salida);
        escenarios.conciliar(escenario);
        long corte = escenario.corteId();
        int total = contar("SELECT count(*) FROM transacciones_canonicas WHERE corte_id = ?", corte);
        int conciliadas = contar(
                "SELECT count(*) FROM transacciones_canonicas WHERE corte_id = ? AND estado = 'CONCILIADA'", corte);
        Map<String, Object> una = jdbc.queryForMap(
                "SELECT t.voucher, t.lote, c.valor::text AS comision FROM transacciones_canonicas t"
                        + " JOIN calculos c ON c.transaccion_id = t.id AND c.concepto = 'COMISION' AND c.vigente"
                        + " WHERE t.corte_id = ? AND t.voucher IS NOT NULL ORDER BY t.id LIMIT 1",
                corte);

        mvc.perform(get("/api/v1/cortes/" + corte + "/transacciones")
                        .param("size", "5")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(total))
                .andExpect(jsonPath("$.content.length()").value(Math.min(5, total)))
                .andExpect(jsonPath("$.size").value(5))
                .andExpect(jsonPath("$.content[0].valorBruto").isString())
                .andExpect(jsonPath("$.content[0].numeroDiarioAx").isEmpty());
        mvc.perform(get("/api/v1/cortes/" + corte + "/transacciones")
                        .param("estado", "CONCILIADA")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(conciliadas));
        String cuerpo = mvc.perform(get("/api/v1/cortes/" + corte + "/transacciones")
                        .param("q", (String) una.get("voucher"))
                        .with(UsuariosDePrueba.sesion(usuarios, "ANALISTA")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        List<Map<String, Object>> encontradas = JsonPath.read(cuerpo, "$.content");
        assertThat(encontradas)
                .isNotEmpty()
                .anySatisfy(fila -> assertThat(fila)
                        .containsEntry("voucher", una.get("voucher"))
                        .containsEntry("lote", una.get("lote"))
                        .containsEntry("comision", una.get("comision")));
    }

    @Test
    @DisplayName("CP-024-01-7 El detalle se exporta a Excel con los mismos filtros: una fila por voucher bajo los"
            + " encabezados de la tabla, con el estado en palabras y el total del valor (AP-396)")
    void exportarTransacciones() throws Exception {
        EscenarioDeConciliacion escenarios = new EscenarioDeConciliacion(ingesta, corridas, usuariosConsulta, jdbc);
        Escenario escenario = escenarios.preparar(salida);
        escenarios.conciliar(escenario);
        int conciliadas = contar(
                "SELECT count(*) FROM transacciones_canonicas WHERE corte_id = ? AND estado = 'CONCILIADA'",
                escenario.corteId());

        MvcResult descarga = descargar(get("/api/v1/cortes/" + escenario.corteId() + "/transacciones/export.xlsx")
                .param("estado", "CONCILIADA")
                .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")));
        assertThat(descarga.getResponse().getContentType())
                .isEqualTo("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        assertThat(descarga.getResponse().getHeader("Content-Disposition"))
                .contains("corte-")
                .contains(".xlsx");
        byte[] libro = descarga.getResponse().getContentAsByteArray();

        try (XSSFWorkbook leido = new XSSFWorkbook(new ByteArrayInputStream(libro))) {
            Sheet hoja = leido.getSheet("Vales");
            assertThat(hoja.getRow(0).getCell(1).getStringCellValue()).isEqualTo("Vale");
            assertThat(hoja.getLastRowNum())
                    .as("una fila por vale y la del total")
                    .isEqualTo(conciliadas + 1);
            assertThat(hoja.getRow(1).getCell(7).getStringCellValue()).isEqualTo("Conciliado");
            assertThat(hoja.getRow(1).getCell(5).getCellType()).isEqualTo(CellType.NUMERIC);
            assertThat(hoja.getRow(conciliadas + 1).getCell(0).getStringCellValue())
                    .isEqualTo("Total");
            assertThat(BigDecimal.valueOf(
                            hoja.getRow(conciliadas + 1).getCell(5).getNumericCellValue()))
                    .isEqualByComparingTo(jdbc.queryForObject(
                            "SELECT sum(valor_bruto) FROM transacciones_canonicas WHERE corte_id = ?"
                                    + " AND estado = 'CONCILIADA'",
                            BigDecimal.class,
                            escenario.corteId()));
        }
    }

    @Test
    @DisplayName("CP-024-01-8 El resumen de la corrida en Excel trae el liquidador, la ecuación de control que cuadra,"
            + " sus insumos y, aparte, su sello (AP-396)")
    void resumenEnExcel() throws Exception {
        EscenarioDeConciliacion escenarios = new EscenarioDeConciliacion(ingesta, corridas, usuariosConsulta, jdbc);
        long corrida = escenarios.conciliar(escenarios.preparar(salida));
        String total = jdbc.queryForObject(
                "SELECT resultados -> 'montos' ->> 'total' FROM corridas WHERE id = ?", String.class, corrida);

        byte[] libro = descargar(get("/api/v1/corridas/" + corrida + "/resumen.xlsx")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .getResponse()
                .getContentAsByteArray();

        try (XSSFWorkbook leido = new XSSFWorkbook(new ByteArrayInputStream(libro))) {
            assertThat(leido.getSheet("Resumen").getRow(1).getCell(1).getStringCellValue())
                    .isEqualTo("Diners Club");
            assertThat(leido.getSheet("Resumen").getRow(3).getCell(1).getStringCellValue())
                    .isEqualTo("Conciliación");
            Sheet tecnicos = leido.getSheet("Datos técnicos");
            assertThat(tecnicos.getRow(1).getCell(1).getStringCellValue()).isEqualTo(Long.toString(corrida));
            assertThat(tecnicos.getRow(tecnicos.getLastRowNum()).getCell(1).getStringCellValue())
                    .as("la huella de un insumo")
                    .hasSize(64);
            Sheet ecuacion = leido.getSheet("Ecuación de control");
            assertThat(ecuacion.getRow(1).getCell(0).getStringCellValue()).isEqualTo("Total del archivo");
            assertThat(BigDecimal.valueOf(ecuacion.getRow(1).getCell(2).getNumericCellValue()))
                    .isEqualByComparingTo(total);
            assertThat(ecuacion.getRow(ecuacion.getLastRowNum()).getCell(1).getNumericCellValue())
                    .isZero();
            assertThat(leido.getSheet("Insumos").getLastRowNum()).isPositive();
        }
        mvc.perform(get("/api/v1/corridas/999999999/resumen.xlsx").with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("CP-024-01-9 El detalle de un corte que no existe es 404, y un estado, un orden o un tamaño no"
            + " admitidos son una petición inválida")
    void transaccionesNoValidas() throws Exception {
        mvc.perform(get("/api/v1/cortes/999999999/transacciones").with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isNotFound());
        for (String[] parametro : List.of(
                new String[] {"estado", "INVENTADO"}, new String[] {"sort", "raw,asc"}, new String[] {"size", "501"})) {
            mvc.perform(get("/api/v1/cortes/1/transacciones")
                            .param(parametro[0], parametro[1])
                            .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                    .andExpect(status().isBadRequest());
        }
    }

    /** Una descarga en streaming termina en un segundo despacho, asíncrono. */
    private MvcResult descargar(MockHttpServletRequestBuilder peticion) throws Exception {
        MvcResult iniciada =
                mvc.perform(peticion).andExpect(request().asyncStarted()).andReturn();
        return mvc.perform(asyncDispatch(iniciada)).andExpect(status().isOk()).andReturn();
    }

    private int contar(String sql, long id) {
        return jdbc.queryForObject(sql, Integer.class, id);
    }

    @Test
    @DisplayName("CP-024-01-5 Un corte que no existe es 404, y un período que no es un mes es una petición inválida")
    void noValidos() throws Exception {
        mvc.perform(get("/api/v1/cortes/999999999").with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/corridas")
                        .param("periodo", "2026-13")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/corridas")
                        .param("sort", "estado,asc")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isBadRequest());
    }
}
