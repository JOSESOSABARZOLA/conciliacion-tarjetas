package com.veris.conciliacion.api.integracion.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.veris.conciliacion.api.integracion.BaseDeDatosDePrueba;
import com.veris.conciliacion.api.integracion.ConfiguracionDePrueba;
import com.veris.conciliacion.api.integracion.corrida.EscenarioDeConciliacion;
import com.veris.conciliacion.api.integracion.corrida.EscenarioDeConciliacion.Escenario;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaService;
import com.veris.conciliacion.batch.aplicacion.exportacion.ExportacionService;
import com.veris.conciliacion.batch.aplicacion.exportacion.ExportacionService.Solicitud;
import com.veris.conciliacion.batch.aplicacion.exportacion.ExportacionService.VistaPrevia;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaService;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioService;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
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
@AutoConfigureMockMvc
@DisplayName("Bandeja de errores y reproceso (SCR-008; HU-036 a HU-038)")
class BandejaDeErroresTest {

    private static final String ABIERTOS = "SELECT count(*) FROM errores_conciliacion WHERE corte_id = ?"
            + " AND estado NOT IN ('RESUELTO_MATCH','RESUELTO_SOBRANTE','DESCARTADO')";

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
    private ExportacionService exportaciones;

    @Autowired
    private JdbcTemplate jdbc;

    @TempDir
    private Path salida;

    @Test
    @DisplayName(
            "CP-036-02-1 La bandeja agrupa por motivo con su acción sugerida, y cada error trae su diagnóstico y lo"
                    + " que se puede hacer con él")
    void bandeja() throws Exception {
        Escenario escenario = conciliado();

        String resumen = mvc.perform(get("/api/v1/cortes/" + escenario.corteId() + "/errores/resumen")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        List<String> sugeridas = JsonPath.read(resumen, "$.porMotivo[*].accionSugerida");
        assertThat(sugeridas).isNotEmpty().allSatisfy(texto -> assertThat(texto).isNotBlank());

        mvc.perform(get("/api/v1/cortes/" + escenario.corteId() + "/errores")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].diagnostico.queHacer").isString())
                .andExpect(jsonPath("$.content[0].accionesDisponibles[0]").value("DESCARTAR"))
                .andExpect(jsonPath("$.content[0].accionesDisponibles[1]").value("MARCAR_INVESTIGACION"))
                .andExpect(jsonPath("$.content[0].asignadoA").isEmpty())
                .andExpect(jsonPath("$.content[0].corridaResolucionId").isEmpty());
    }

    @Test
    @DisplayName(
            "CP-037-03-1 Descartar exige justificación; con ella el error queda descartado con quién y cuándo, deja"
                    + " de estar abierto, el vale sigue sin cuadrar y no se descarta dos veces")
    void descartar() throws Exception {
        Escenario escenario = conciliado();
        long error = unError(escenario, "SIN_REGISTRO");
        long analista = idDe("ANALISTA");
        int abiertos = contar(ABIERTOS, escenario.corteId());

        mvc.perform(acciones("ANALISTA", "{\"errorIds\":[" + error + "],\"accion\":\"DESCARTAR\",\"parametros\":{}}"))
                .andExpect(status().isBadRequest());
        mvc.perform(acciones("ANALISTA", descartar(error)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aplicados[0].errorId").value(error))
                .andExpect(jsonPath("$.aplicados[0].estado").value("DESCARTADO"))
                .andExpect(jsonPath("$.rechazados").isEmpty());

        Map<String, Object> fila = jdbc.queryForMap(
                "SELECT e.resuelto_por, e.resuelto_at, e.justificacion, t.estado AS vale"
                        + " FROM errores_conciliacion e JOIN transacciones_canonicas t ON t.id = e.transaccion_id"
                        + " WHERE e.id = ?",
                error);
        assertThat(fila.get("resuelto_por")).isEqualTo(analista);
        assertThat(fila.get("resuelto_at")).isNotNull();
        assertThat(fila.get("justificacion")).isEqualTo("Vale de prueba que no corresponde al corte");
        assertThat(fila.get("vale")).isEqualTo("NO_CUADRADA");
        assertThat(contar(ABIERTOS, escenario.corteId())).isEqualTo(abiertos - 1);
        assertThat(contar(
                        "SELECT count(*) FROM auditoria WHERE accion = 'ERROR_DESCARTADO' AND registro_id = ?", error))
                .isEqualTo(1);

        mvc.perform(acciones("ANALISTA", descartar(error)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aplicados").isEmpty())
                .andExpect(jsonPath("$.rechazados[0].porQue").value("El error está DESCARTADO: ya no se puede tratar"));
    }

    @Test
    @DisplayName("CP-037-01-1 Las acciones aún no disponibles se rechazan fila a fila con su motivo, y un auditor no"
            + " puede tratar errores")
    void noDisponiblesYRoles() throws Exception {
        Escenario escenario = conciliado();
        long error = unError(escenario, "DIF_VALOR_CENTAVOS");

        mvc.perform(acciones(
                        "CONTADORA",
                        "{\"errorIds\":[" + error + "],\"accion\":\"RECLASIFICAR\","
                                + "\"parametros\":{\"bancoDestinoId\":1}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aplicados").isEmpty())
                .andExpect(jsonPath("$.rechazados[0].errorId").value(error))
                .andExpect(jsonPath("$.rechazados[0].porQue").value(containsString("reclasificar a otro banco")));
        mvc.perform(acciones("AUDITOR", descartar(error))).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("CP-037-02-1 Marcar para investigación lo asigna a un usuario que opera y queda en su historia; un"
            + " auditor no puede recibirlo")
    void investigar() throws Exception {
        Escenario escenario = conciliado();
        long error = unError(escenario, "SIN_REGISTRO");
        long contadora = idDe("CONTADORA");
        long auditor = idDe("AUDITOR");

        mvc.perform(asignar(error, contadora))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("EN_INVESTIGACION"))
                .andExpect(jsonPath("$.asignadoA.id").value(contadora))
                .andExpect(jsonPath("$.asignadoA.nombre").value("Prueba CONTADORA"));
        assertThat(contar(
                        "SELECT count(*) FROM auditoria WHERE accion = 'ERROR_EN_INVESTIGACION' AND registro_id = ?",
                        error))
                .isEqualTo(1);

        mvc.perform(asignar(error, auditor)).andExpect(status().isBadRequest());
        mvc.perform(asignar(999_999_999L, contadora)).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("CP-038-01-1 El reproceso con el registro que faltaba resuelve esos errores, no cambia lo conciliado y"
            + " la ecuación de control sigue cuadrando (CP-038-02-1)")
    void reproceso() throws Exception {
        EscenarioDeConciliacion escenarios = escenarios();
        Escenario escenario = escenarios.preparar(salida);
        long origen = escenarios.conciliar(escenario);
        List<Map<String, Object>> conciliados = cruces(escenario);
        List<Long> sinRegistro = jdbc.queryForList(
                "SELECT id FROM errores_conciliacion WHERE corte_id = ? AND motivo = 'SIN_REGISTRO' ORDER BY id",
                Long.class,
                escenario.corteId());
        int reprocesables = contar(
                "SELECT count(*) FROM errores_conciliacion WHERE corte_id = ? AND motivo <> 'RECHAZO_BANCO'"
                        + " AND estado IN ('ABIERTO','EN_INVESTIGACION')",
                escenario.corteId());
        assertThat(sinRegistro).isNotEmpty();
        escenarios.cargarReporteConElRegistroDeCaja(escenario);

        String lanzado = mvc.perform(post("/api/v1/cortes/" + escenario.corteId() + "/reproceso")
                        .with(UsuariosDePrueba.sesion(usuarios, "ANALISTA"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.tipo").value("REPROCESO_ERRORES"))
                .andExpect(jsonPath("$.alcance").value(reprocesables))
                .andReturn()
                .getResponse()
                .getContentAsString();
        long reproceso = ((Number) JsonPath.read(lanzado, "$.corridaId")).longValue();
        escenarios.esperar(reproceso);

        Map<String, Object> corrida = jdbc.queryForMap(
                "SELECT estado, tipo, corrida_origen_id,"
                        + " (resultados->>'cuadra_conteo')::boolean AND (resultados->>'cuadra_monto')::boolean AS cuadra"
                        + " FROM corridas WHERE id = ?",
                reproceso);
        assertThat(corrida)
                .containsEntry("estado", "COMPLETADA")
                .containsEntry("tipo", "REPROCESO_ERRORES")
                .containsEntry("corrida_origen_id", origen)
                .containsEntry("cuadra", true);
        assertThat(jdbc.queryForList(
                        "SELECT DISTINCT estado FROM errores_conciliacion WHERE id IN ("
                                + String.join(
                                        ",",
                                        sinRegistro.stream()
                                                .map(String::valueOf)
                                                .toList()) + ")",
                        String.class))
                .containsExactly("RESUELTO_MATCH");
        assertThat(contar(
                        "SELECT count(*) FROM errores_conciliacion WHERE corte_id = ? AND estado = 'ABIERTO'"
                                + " AND motivo <> 'RECHAZO_BANCO' AND intentos_reproceso = 1",
                        escenario.corteId()))
                .isEqualTo(reprocesables - sinRegistro.size());
        assertThat(contar(
                        "SELECT count(*) FROM errores_conciliacion WHERE corte_id = ? AND estado = 'EN_REPROCESO'",
                        escenario.corteId()))
                .isZero();
        assertThat(cruces(escenario)).containsAll(conciliados).hasSize(conciliados.size() + sinRegistro.size());

        mvc.perform(get("/api/v1/cortes/" + escenario.corteId() + "/errores")
                        .param("estado", "RESUELTO_MATCH")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].corridaResolucionId").value(reproceso))
                .andExpect(jsonPath("$.content[0].accionesDisponibles").isEmpty());
        mvc.perform(get("/api/v1/corridas/" + reproceso + "/progreso")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paso").value("CONTROLAR"))
                .andExpect(jsonPath("$.porcentaje").value(100));
    }

    @Test
    @DisplayName("CP-038-01-2 En el reproceso, lo que caja registró con otra autorización se propone por el segundo"
            + " nivel: el error sale de la bandeja y el vale espera a una persona")
    void reprocesoConPropuestas() throws Exception {
        EscenarioDeConciliacion escenarios = escenarios();
        Escenario escenario = escenarios.preparar(salida);
        escenarios.conciliar(escenario);
        List<Map<String, Object>> conciliados = cruces(escenario);
        List<Long> sinRegistro = jdbc.queryForList(
                "SELECT transaccion_id FROM errores_conciliacion WHERE corte_id = ? AND motivo = 'SIN_REGISTRO'"
                        + " ORDER BY id",
                Long.class,
                escenario.corteId());
        assertThat(sinRegistro).hasSize(2);
        escenarios.cargarReporteConElRegistroDeCajaYOtraAutorizacion(escenario);

        String lanzado = mvc.perform(post("/api/v1/cortes/" + escenario.corteId() + "/reproceso")
                        .with(UsuariosDePrueba.sesion(usuarios, "ANALISTA"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isAccepted())
                .andReturn()
                .getResponse()
                .getContentAsString();
        long reproceso = ((Number) JsonPath.read(lanzado, "$.corridaId")).longValue();
        escenarios.esperar(reproceso);

        assertThat(jdbc.queryForMap(
                        "SELECT estado, (resultados->>'cuadra_conteo')::boolean"
                                + " AND (resultados->>'cuadra_monto')::boolean AS cuadra,"
                                + " (resultados->'conteos'->>'propuestas_debiles')::int AS debiles"
                                + " FROM corridas WHERE id = ?",
                        reproceso))
                .containsEntry("estado", "COMPLETADA")
                .containsEntry("cuadra", true)
                .containsEntry("debiles", 2);
        String vales =
                String.join(",", sinRegistro.stream().map(String::valueOf).toList());
        assertThat(jdbc.queryForList(
                        "SELECT DISTINCT estado FROM transacciones_canonicas WHERE id IN (" + vales + ")",
                        String.class))
                .containsExactly("PROPUESTA_DEBIL");
        assertThat(jdbc.queryForList(
                        "SELECT DISTINCT tipo || '/' || estado || '/' || regla_aplicada FROM matches"
                                + " WHERE corrida_id = ? AND transaccion_id IN (" + vales + ")",
                        String.class,
                        reproceso))
                .as("ninguno de nivel débil queda conciliado sin confirmación (CA-019-02)")
                .containsExactly("DEBIL/PROPUESTO/vale-cxc-por-fecha");
        assertThat(jdbc.queryForList(
                        "SELECT DISTINCT estado FROM errores_conciliacion WHERE transaccion_id IN (" + vales + ")",
                        String.class))
                .containsExactly("RESUELTO_MATCH");
        assertThat(cruces(escenario))
                .as("lo conciliado no cambia y las propuestas no cuentan como conciliadas")
                .containsExactlyInAnyOrderElementsOf(conciliados);
    }

    @Test
    @DisplayName("CP-038-03-1 Sin conciliación previa o con el corte cerrado no se reprocesa, y sin errores abiertos"
            + " tampoco")
    void reprocesoNoAdmitido() throws Exception {
        EscenarioDeConciliacion escenarios = escenarios();
        Escenario sinConciliar = escenarios.preparar(salida.resolve("sin-conciliar"));
        mvc.perform(reprocesar(sinConciliar.corteId())).andExpect(status().isConflict());

        Escenario escenario = escenarios.preparar(salida.resolve("conciliado"));
        escenarios.conciliar(escenario);
        List<Long> pendientes = jdbc.queryForList(
                "SELECT id FROM errores_conciliacion WHERE corte_id = ? AND motivo <> 'RECHAZO_BANCO'",
                Long.class,
                escenario.corteId());
        mvc.perform(acciones(
                        "ANALISTA",
                        "{\"errorIds\":" + pendientes + ",\"accion\":\"DESCARTAR\","
                                + "\"parametros\":{\"justificacion\":\"Prueba sin errores por reprocesar\"}}"))
                .andExpect(status().isOk());
        mvc.perform(reprocesar(escenario.corteId()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.codigo").value("SIN_ERRORES_ABIERTOS"));

        // El cierre aún no tiene operación: se simula como lo dejaría la contadora (ck_corte_cerrado)
        jdbc.update(
                "UPDATE cortes SET estado = 'CERRADO', aprobado_por = ?, aprobado_at = now() WHERE id = ?",
                idDe("CONTADORA"),
                sinConciliar.corteId());
        mvc.perform(reprocesar(sinConciliar.corteId()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("PERIODO_CERRADO"));
    }

    @Test
    @DisplayName("CP-037-02-2 Una partida en varias líneas se concilia desde la bandeja con todas sus líneas: con"
            + " justificación, un cruce manual por línea, el vale conciliado, el error resuelto con quién y por qué, y"
            + " una línea del archivo de BC por cada una (AP-364)")
    void conciliarVariasLineas() throws Exception {
        EscenarioDeConciliacion escenarios = escenarios();
        Escenario escenario = escenarios.preparar(salida);
        escenarios.cargarReporteConUnaEnVariasLineas(escenario);
        escenarios.conciliar(escenario);
        long error = unError(escenario, "PARTIDA_EN_VARIAS_LINEAS");
        long vale =
                jdbc.queryForObject("SELECT transaccion_id FROM errores_conciliacion WHERE id = ?", Long.class, error);
        long analista = idDe("ANALISTA");

        mvc.perform(get("/api/v1/cortes/" + escenario.corteId() + "/errores")
                        .param("motivo", "PARTIDA_EN_VARIAS_LINEAS")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(error))
                .andExpect(jsonPath("$.content[0].accionesDisponibles[2]").value("CONCILIAR_VARIAS_LINEAS"))
                .andExpect(jsonPath("$.content[0].diferencia").value(matchesPattern("0(\\.0+)?")));
        mvc.perform(get("/api/v1/cortes/" + escenario.corteId() + "/errores")
                        .param("motivo", "SIN_REGISTRO")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(jsonPath("$.content[0].accionesDisponibles[?(@ == 'CONCILIAR_VARIAS_LINEAS')]")
                        .isEmpty());

        mvc.perform(acciones("ANALISTA", variasLineas(error, null))).andExpect(status().isBadRequest());
        mvc.perform(acciones("ANALISTA", variasLineas(unError(escenario, "SIN_REGISTRO"), "No corresponde")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aplicados").isEmpty())
                .andExpect(jsonPath("$.rechazados[0].porQue").value(containsString("Partida en varias líneas")));
        mvc.perform(acciones("ANALISTA", variasLineas(error, "Caja registró el cobro en dos líneas")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aplicados[0].errorId").value(error))
                .andExpect(jsonPath("$.aplicados[0].estado").value("RESUELTO_MATCH"))
                .andExpect(jsonPath("$.rechazados").isEmpty());

        List<Map<String, Object>> creados = jdbc.queryForList(
                "SELECT id, tipo, estado, varias_lineas, confirmado_por, regla_aplicada FROM matches"
                        + " WHERE transaccion_id = ? AND estado IN ('PROPUESTO','CONFIRMADO') ORDER BY id",
                vale);
        assertThat(creados)
                .hasSize(2)
                .allSatisfy(cruce -> assertThat(cruce)
                        .containsEntry("tipo", "MANUAL")
                        .containsEntry("estado", "CONFIRMADO")
                        .containsEntry("varias_lineas", true)
                        .containsEntry("confirmado_por", analista)
                        .containsEntry("regla_aplicada", "partida-en-varias-lineas"));
        assertThat(jdbc.queryForObject(
                        "SELECT sum(p.valor) = t.valor_bruto FROM matches m"
                                + " JOIN partidas_abiertas_erp p ON p.id = m.partida_erp_id"
                                + " JOIN transacciones_canonicas t ON t.id = m.transaccion_id"
                                + " WHERE m.transaccion_id = ? AND m.estado = 'CONFIRMADO' GROUP BY t.valor_bruto",
                        Boolean.class,
                        vale))
                .as("las líneas suman el vale al centavo")
                .isTrue();
        Map<String, Object> fila = jdbc.queryForMap(
                "SELECT e.estado, e.resuelto_match_id, e.resuelto_por, e.justificacion, t.estado AS vale"
                        + " FROM errores_conciliacion e JOIN transacciones_canonicas t ON t.id = e.transaccion_id"
                        + " WHERE e.id = ?",
                error);
        assertThat(fila)
                .containsEntry("estado", "RESUELTO_MATCH")
                .containsEntry("resuelto_match_id", creados.getFirst().get("id"))
                .containsEntry("resuelto_por", analista)
                .containsEntry("justificacion", "Caja registró el cobro en dos líneas")
                .containsEntry("vale", "CONCILIADA");
        assertThat(contar(
                        "SELECT count(*) FROM auditoria WHERE accion = 'ERROR_CONCILIADO_VARIAS_LINEAS'"
                                + " AND registro_id = ?",
                        error))
                .isOne();
        assertThat(contar(
                        "SELECT count(*) FROM auditoria a JOIN matches m ON m.id = a.registro_id"
                                + " WHERE a.accion = 'MATCH_CONFIRMADO' AND a.tabla = 'matches' AND m.transaccion_id = ?",
                        vale))
                .isEqualTo(2);
        mvc.perform(acciones("ANALISTA", variasLineas(error, "Otra vez")))
                .andExpect(jsonPath("$.aplicados").isEmpty())
                .andExpect(jsonPath("$.rechazados[0].errorId").value(error));
        mvc.perform(get("/api/v1/cortes/" + escenario.corteId() + "/matches-debiles")
                        .param("estado", "CONFIRMADO")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.transaccionId == " + vale + ")]")
                        .isEmpty());

        long exportacion = exportaciones
                .generar(
                        new Solicitud(
                                escenario.corteId(),
                                LocalDate.of(2026, 12, 3),
                                List.of(ExportacionService.PLANTILLA_CXC),
                                true),
                        usuariosConsulta.idDelSistema())
                .archivos()
                .getFirst()
                .id();
        String archivo = new String(
                exportaciones
                        .descargar(exportacion, usuariosConsulta.idDelSistema())
                        .contenido(),
                StandardCharsets.UTF_8);
        Map<String, Object> delVale = jdbc.queryForMap(
                "SELECT t.valor_bruto, p.voucher FROM transacciones_canonicas t"
                        + " JOIN matches m ON m.transaccion_id = t.id AND m.estado = 'CONFIRMADO'"
                        + " JOIN partidas_abiertas_erp p ON p.id = m.partida_erp_id WHERE t.id = ? LIMIT 1",
                vale);
        List<String[]> suyas = archivo.lines()
                .skip(1)
                .map(linea -> linea.split("\\|", -1))
                .filter(columnas -> columnas[13].equals(delVale.get("voucher")))
                .toList();
        assertThat(suyas).as("una línea por cada cuenta por cobrar").hasSize(2);
        assertThat(suyas.stream().map(columnas -> new BigDecimal(columnas[4])).reduce(BigDecimal.ZERO, BigDecimal::add))
                .isEqualByComparingTo((BigDecimal) delVale.get("valor_bruto"));
        assertThat(suyas.stream().map(columnas -> columnas[14]).distinct())
                .as("cada una con su asiento")
                .hasSize(2);
        comprobarElDetalle(exportacion, archivo);
        assertThat(jdbc.queryForObject(
                        "SELECT jsonb_array_length(contenido) FROM exportacion_detalle"
                                + " WHERE exportacion_id = ? AND transaccion_id = ?",
                        Integer.class,
                        exportacion,
                        vale))
                .as("el detalle del vale guarda sus dos líneas")
                .isEqualTo(2);
    }

    @Test
    @DisplayName("CP-037-02-4 Una diferencia de valor se acepta desde la bandeja: con justificación y el importe de AX"
            + " elegido, el vale queda conciliado con un cruce manual que guarda la diferencia, el archivo de BC lleva"
            + " el importe de AX y el control de la vista previa sigue cuadrando (AP-367)")
    void aceptarDiferenciaConElImporteDeAx() throws Exception {
        Escenario escenario = conciliado();
        long error = unError(escenario, "DIF_VALOR_CENTAVOS");
        long vale =
                jdbc.queryForObject("SELECT transaccion_id FROM errores_conciliacion WHERE id = ?", Long.class, error);
        long analista = idDe("ANALISTA");

        mvc.perform(get("/api/v1/cortes/" + escenario.corteId() + "/errores")
                        .param("motivo", "DIF_VALOR_CENTAVOS")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(error))
                .andExpect(jsonPath("$.content[0].accionesDisponibles").value(hasItem("ACEPTAR_AJUSTE")));
        mvc.perform(acciones("ANALISTA", ajuste(error, null, "CXC"))).andExpect(status().isBadRequest());
        mvc.perform(acciones("ANALISTA", ajuste(error, "Redondeo de caja", null)))
                .andExpect(status().isBadRequest());
        mvc.perform(acciones("ANALISTA", ajuste(unError(escenario, "SIN_REGISTRO"), "No corresponde", "CXC")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aplicados").isEmpty())
                .andExpect(jsonPath("$.rechazados[0].porQue").value(containsString("Diferencia de valor")));
        mvc.perform(acciones("ANALISTA", ajuste(error, "Redondeo de caja", "CXC")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aplicados[0].errorId").value(error))
                .andExpect(jsonPath("$.aplicados[0].estado").value("RESUELTO_MATCH"))
                .andExpect(jsonPath("$.rechazados").isEmpty());

        Map<String, Object> cruce = jdbc.queryForMap(
                "SELECT m.id, m.tipo, m.estado, m.regla_aplicada, m.confirmado_por, m.varias_lineas,"
                        + " m.diferencia_valor = t.valor_bruto - p.valor AS guarda_la_diferencia,"
                        + " m.diferencia_valor <> 0 AS con_diferencia, p.valor AS de_ax, t.estado AS estado_del_vale"
                        + " FROM matches m JOIN transacciones_canonicas t ON t.id = m.transaccion_id"
                        + " JOIN partidas_abiertas_erp p ON p.id = m.partida_erp_id"
                        + " WHERE m.transaccion_id = ? AND m.estado = 'CONFIRMADO'",
                vale);
        assertThat(cruce)
                .containsEntry("tipo", "MANUAL")
                .containsEntry("regla_aplicada", "aceptar-diferencia-importe-cxc")
                .containsEntry("confirmado_por", analista)
                .containsEntry("varias_lineas", false)
                .containsEntry("guarda_la_diferencia", true)
                .containsEntry("con_diferencia", true)
                .containsEntry("estado_del_vale", "CONCILIADA");
        assertThat(jdbc.queryForMap(
                        "SELECT estado, resuelto_match_id, resuelto_por, justificacion FROM errores_conciliacion"
                                + " WHERE id = ?",
                        error))
                .containsEntry("estado", "RESUELTO_MATCH")
                .containsEntry("resuelto_match_id", cruce.get("id"))
                .containsEntry("resuelto_por", analista)
                .containsEntry("justificacion", "Redondeo de caja");
        assertThat(contar(
                        "SELECT count(*) FROM auditoria WHERE accion = 'ERROR_AJUSTE_ACEPTADO' AND registro_id = ?",
                        error))
                .isOne();
        mvc.perform(acciones("ANALISTA", ajuste(error, "Otra vez", "VALE")))
                .andExpect(jsonPath("$.aplicados").isEmpty())
                .andExpect(jsonPath("$.rechazados[0].errorId").value(error));

        VistaPrevia vista = exportaciones.previsualizar(new Solicitud(
                escenario.corteId(), LocalDate.of(2026, 12, 3), List.of(ExportacionService.PLANTILLA_CXC), true));
        assertThat(vista.control().diferencias().valor()).isNotZero();
        assertThat(vista.control().cuadra())
                .as("el banco es el archivo, el resto y las diferencias")
                .isTrue();
        String archivo = exportarYDescargar(escenario);
        // Se compara el importe, no su texto: el CSV de VERIS no lleva el cero final (AP-491)
        assertThat(new BigDecimal(lineaDelVale(archivo, vale)[4]))
                .as("el importe de la cuenta por cobrar de AX")
                .isEqualByComparingTo((BigDecimal) cruce.get("de_ax"));
    }

    @Test
    @DisplayName("CP-037-02-5 Con el importe del vale elegido, el archivo de BC lleva el importe del vale (AP-367)")
    void aceptarDiferenciaConElImporteDelVale() throws Exception {
        Escenario escenario = conciliado();
        long error = unError(escenario, "DIF_VALOR_CENTAVOS");
        long vale =
                jdbc.queryForObject("SELECT transaccion_id FROM errores_conciliacion WHERE id = ?", Long.class, error);

        mvc.perform(acciones("ANALISTA", ajuste(error, "El banco pagó lo correcto", "VALE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aplicados[0].estado").value("RESUELTO_MATCH"));

        assertThat(jdbc.queryForObject(
                        "SELECT regla_aplicada FROM matches WHERE transaccion_id = ? AND estado = 'CONFIRMADO'",
                        String.class,
                        vale))
                .isEqualTo("aceptar-diferencia-importe-vale");
        BigDecimal delVale = jdbc.queryForObject(
                "SELECT valor_bruto FROM transacciones_canonicas WHERE id = ?", BigDecimal.class, vale);
        // Se compara el importe, no su texto: el CSV de VERIS no lleva el cero final (AP-491)
        assertThat(new BigDecimal(lineaDelVale(exportarYDescargar(escenario), vale)[4]))
                .isEqualByComparingTo(delVale);
    }

    /** Genera el archivo de BC del corte y lo devuelve como texto. */
    private String exportarYDescargar(Escenario escenario) {
        long exportacion = exportaciones
                .generar(
                        new Solicitud(
                                escenario.corteId(),
                                LocalDate.of(2026, 12, 3),
                                List.of(ExportacionService.PLANTILLA_CXC),
                                true),
                        usuariosConsulta.idDelSistema())
                .archivos()
                .getFirst()
                .id();
        String archivo = new String(
                exportaciones
                        .descargar(exportacion, usuariosConsulta.idDelSistema())
                        .contenido(),
                StandardCharsets.UTF_8);
        comprobarElDetalle(exportacion, archivo);
        return archivo;
    }

    /** La línea del archivo de BC que apunta el detalle de la exportación para un vale, en columnas. */
    private String[] lineaDelVale(String archivo, long vale) {
        int nroLinea = jdbc.queryForObject(
                "SELECT nro_linea FROM exportacion_detalle WHERE transaccion_id = ? AND NOT anulada",
                Integer.class,
                vale);
        return archivo.lines().skip(nroLinea).findFirst().orElseThrow().split("\\|", -1);
    }

    /**
     * Cada fila del detalle apunta a la línea del archivo de su propio vale: la del asiento de su cuenta por cobrar
     * (AP-364: el vale de varias líneas da más de una línea y no debe desfasar a los siguientes).
     */
    private void comprobarElDetalle(long exportacion, String archivo) {
        List<String> lineas = archivo.lines().skip(1).toList();
        List<Map<String, Object>> filas = jdbc.queryForList(
                "SELECT d.transaccion_id, d.nro_linea, array_agg(p.asiento_erp) AS asientos"
                        + " FROM exportacion_detalle d"
                        + " JOIN matches m ON m.transaccion_id = d.transaccion_id AND m.estado = 'CONFIRMADO'"
                        + " JOIN partidas_abiertas_erp p ON p.id = m.partida_erp_id"
                        + " WHERE d.exportacion_id = ? GROUP BY d.transaccion_id, d.nro_linea",
                exportacion);
        assertThat(filas).isNotEmpty();
        for (Map<String, Object> fila : filas) {
            int nroLinea = ((Number) fila.get("nro_linea")).intValue();
            String asiento = lineas.get(nroLinea - 1).split("\\|", -1)[14];
            List<Object> asientos;
            try {
                asientos = List.of((Object[]) ((java.sql.Array) fila.get("asientos")).getArray());
            } catch (java.sql.SQLException e) {
                throw new IllegalStateException(e);
            }
            assertThat(asientos)
                    .as("la línea %d es del vale %s", nroLinea, fila.get("transaccion_id"))
                    .contains(asiento);
        }
    }

    @Test
    @DisplayName("CP-037-02-3 Una partida en varias líneas no se concilia si entretanto se cargó un reporte de AX más"
            + " reciente: se pide reprocesar y nada cambia (AP-364)")
    void variasLineasConOtroReporte() throws Exception {
        EscenarioDeConciliacion escenarios = escenarios();
        Escenario escenario = escenarios.preparar(salida);
        escenarios.cargarReporteConUnaEnVariasLineas(escenario);
        escenarios.conciliar(escenario);
        long error = unError(escenario, "PARTIDA_EN_VARIAS_LINEAS");
        escenarios.cargarReporteConElRegistroDeCaja(escenario);

        mvc.perform(acciones("ANALISTA", variasLineas(error, "Caja registró el cobro en dos líneas")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aplicados").isEmpty())
                .andExpect(jsonPath("$.rechazados[0].porQue").value(containsString("reprocese")));
        assertThat(jdbc.queryForObject("SELECT estado FROM errores_conciliacion WHERE id = ?", String.class, error))
                .isEqualTo("ABIERTO");
        assertThat(contar(
                        "SELECT count(*) FROM matches m JOIN errores_conciliacion e ON e.transaccion_id ="
                                + " m.transaccion_id WHERE e.id = ? AND m.estado IN ('PROPUESTO','CONFIRMADO')",
                        error))
                .isZero();
    }

    private EscenarioDeConciliacion escenarios() {
        return new EscenarioDeConciliacion(ingesta, corridas, usuariosConsulta, jdbc);
    }

    private Escenario conciliado() throws Exception {
        EscenarioDeConciliacion escenarios = escenarios();
        Escenario escenario = escenarios.preparar(salida);
        escenarios.conciliar(escenario);
        return escenario;
    }

    @Test
    @DisplayName("CP-036-02-3 La bandeja filtra por motivo, por estado, por los dos o por ninguno, y cada página trae"
            + " exactamente los errores guardados que cumplen los filtros (AP-323)")
    void filtros() throws Exception {
        Escenario escenario = conciliado();
        long corte = escenario.corteId();
        String motivo = jdbc.queryForObject(
                "SELECT motivo FROM errores_conciliacion WHERE corte_id = ? AND estado = 'ABIERTO'"
                        + " GROUP BY motivo ORDER BY count(*) DESC, motivo LIMIT 1",
                String.class,
                corte);
        mvc.perform(acciones("ANALISTA", descartar(unError(escenario, motivo)))).andExpect(status().isOk());

        comprobarFiltros(corte, null, null);
        comprobarFiltros(corte, motivo, null);
        comprobarFiltros(corte, null, "DESCARTADO");
        comprobarFiltros(corte, motivo, "ABIERTO");
    }

    /** La bandeja con unos filtros trae, en orden de id, los errores guardados del corte que los cumplen. */
    private void comprobarFiltros(long corte, String motivo, String estado) throws Exception {
        MockHttpServletRequestBuilder pedido = get("/api/v1/cortes/" + corte + "/errores")
                .param("size", "500")
                .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR"));
        if (motivo != null) {
            pedido.param("motivo", motivo);
        }
        if (estado != null) {
            pedido.param("estado", estado);
        }
        String cuerpo = mvc.perform(pedido)
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        List<Long> esperados = jdbc
                .queryForList(
                        "SELECT id, motivo, estado FROM errores_conciliacion WHERE corte_id = ? ORDER BY id", corte)
                .stream()
                .filter(fila -> motivo == null || motivo.equals(fila.get("motivo")))
                .filter(fila -> estado == null || estado.equals(fila.get("estado")))
                .map(fila -> ((Number) fila.get("id")).longValue())
                .toList();
        String filtros = "motivo %s y estado %s".formatted(motivo, estado);
        assertThat(esperados).as(filtros).isNotEmpty();
        assertThat(JsonPath.<List<Number>>read(cuerpo, "$.content[*].id").stream()
                        .map(Number::longValue)
                        .toList())
                .as(filtros)
                .containsExactlyElementsOf(esperados);
        assertThat(JsonPath.<Number>read(cuerpo, "$.totalElements").longValue())
                .as(filtros)
                .isEqualTo(esperados.size());
    }

    private long unError(Escenario escenario, String motivo) {
        return jdbc.queryForObject(
                "SELECT min(id) FROM errores_conciliacion WHERE corte_id = ? AND motivo = ?",
                Long.class,
                escenario.corteId(),
                motivo);
    }

    private long idDe(String rol) {
        return usuarios.asegurar(rol.toLowerCase(Locale.ROOT) + ".pruebas@sintetico.invalid", "Prueba " + rol, rol);
    }

    private List<Map<String, Object>> cruces(Escenario escenario) {
        return jdbc.queryForList(
                "SELECT m.transaccion_id, m.partida_erp_id FROM matches m"
                        + " JOIN transacciones_canonicas t ON t.id = m.transaccion_id"
                        + " WHERE t.corte_id = ? AND m.estado = 'CONFIRMADO' ORDER BY m.transaccion_id",
                escenario.corteId());
    }

    private int contar(String sql, long id) {
        return jdbc.queryForObject(sql, Integer.class, id);
    }

    private static String variasLineas(long error, String justificacion) {
        return "{\"errorIds\":[" + error + "],\"accion\":\"CONCILIAR_VARIAS_LINEAS\",\"parametros\":{"
                + (justificacion == null ? "" : "\"justificacion\":\"" + justificacion + "\"") + "}}";
    }

    private static String ajuste(long error, String justificacion, String importe) {
        StringBuilder parametros = new StringBuilder();
        if (justificacion != null) {
            parametros.append("\"justificacion\":\"").append(justificacion).append('"');
        }
        if (importe != null) {
            parametros
                    .append(parametros.isEmpty() ? "" : ",")
                    .append("\"importeAlErp\":\"")
                    .append(importe)
                    .append('"');
        }
        return "{\"errorIds\":[" + error + "],\"accion\":\"ACEPTAR_AJUSTE\",\"parametros\":{" + parametros + "}}";
    }

    private static String descartar(long error) {
        return "{\"errorIds\":[" + error + "],\"accion\":\"DESCARTAR\","
                + "\"parametros\":{\"justificacion\":\"Vale de prueba que no corresponde al corte\"}}";
    }

    private RequestBuilder acciones(String rol, String cuerpo) {
        return post("/api/v1/errores/acciones")
                .with(UsuariosDePrueba.sesion(usuarios, rol))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(cuerpo);
    }

    private RequestBuilder asignar(long error, long usuario) {
        return patch("/api/v1/errores/" + error)
                .with(UsuariosDePrueba.sesion(usuarios, "ANALISTA"))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"asignadoA\":" + usuario + "}");
    }

    private RequestBuilder reprocesar(long corteId) {
        return post("/api/v1/cortes/" + corteId + "/reproceso")
                .with(UsuariosDePrueba.sesion(usuarios, "ANALISTA"))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}");
    }
}
