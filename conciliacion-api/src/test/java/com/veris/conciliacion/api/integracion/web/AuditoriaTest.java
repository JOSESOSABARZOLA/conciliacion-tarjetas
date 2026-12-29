package com.veris.conciliacion.api.integracion.web;

import static org.assertj.core.api.Assertions.assertThat;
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
import java.nio.file.Path;
import java.text.Collator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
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
@DisplayName("Auditoría (SCR-017; HU-059)")
class AuditoriaTest {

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

    @TempDir
    private Path salida;

    @Test
    @DisplayName(
            "CP-059-01-1 La auditoría dice quién hizo qué y cuándo, con el liquidador de la fila auditada, y filtra"
                    + " por usuario, liquidador y varias acciones")
    void quienHizoQue() throws Exception {
        Escenario escenario = conciliado();
        long banco = bancoDelCorte(escenario.corteId());
        long exportacion = exportar(escenario.corteId());
        long analista = usuarios.asegurar("analista.pruebas@sintetico.invalid", "Prueba ANALISTA", "ANALISTA");

        String cuerpo = mvc.perform(get("/api/v1/auditoria")
                        .param("usuarioId", Long.toString(analista))
                        .param("bancoId", Long.toString(banco))
                        .param("accion", "EXPORT_GENERADA", "SOBRANTE_DERIVADO")
                        .param("size", "500")
                        .with(UsuariosDePrueba.sesion(usuarios, "CONTADORA")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        List<Map<String, Object>> eventos = JsonPath.read(cuerpo, "$.content");
        assertThat(eventos)
                .allSatisfy(evento -> assertThat(evento)
                        .containsEntry("usuario", "Prueba ANALISTA")
                        .containsEntry("bancoId", (int) banco));
        Map<String, Object> generada = eventos.stream()
                .filter(evento -> ((Number) evento.get("registroId")).longValue() == exportacion)
                .findFirst()
                .orElseThrow();
        assertThat(generada).containsEntry("accion", "EXPORT_GENERADA").containsEntry("tabla", "exportaciones_erp");
        assertThat(generada.get("accionDescripcion")).asString().isNotBlank();

        long otroBanco = jdbc.queryForObject("SELECT min(id) FROM bancos WHERE id <> ?", Long.class, banco);
        String deOtro = mvc.perform(get("/api/v1/auditoria")
                        .param("bancoId", Long.toString(otroBanco))
                        .param("accion", "EXPORT_GENERADA")
                        .param("size", "500")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(JsonPath.<List<Number>>read(deOtro, "$.content[*].registroId"))
                .noneMatch(id -> id.longValue() == exportacion);
    }

    @Test
    @DisplayName("CP-059-01-7 Las acciones para el filtro son las del catálogo, con su nombre y por orden alfabético;"
            + " el analista no las ve (AP-536)")
    void acciones() throws Exception {
        String cuerpo = mvc.perform(
                        get("/api/v1/auditoria/acciones").with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        List<String> nombres = JsonPath.read(cuerpo, "$.acciones[*].descripcion");
        assertThat(nombres)
                .hasSize(jdbc.queryForObject("SELECT count(*) FROM acciones_auditoria", Integer.class))
                .isSortedAccordingTo(Collator.getInstance(Locale.of("es")));
        assertThat(JsonPath.<List<String>>read(cuerpo, "$.acciones[?(@.codigo == 'EXPORT_GENERADA')].descripcion"))
                .containsExactly("Archivo al ERP generado");
        mvc.perform(get("/api/v1/auditoria/acciones").with(UsuariosDePrueba.sesion(usuarios, "ANALISTA")))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("CP-059-01-2 El detalle trae el contexto tal como se guardó; el analista no ve la auditoría y los"
            + " filtros no válidos se rechazan")
    void detalleYPermisos() throws Exception {
        long exportacion = exportar(conciliado().corteId());
        long evento = jdbc.queryForObject(
                "SELECT id FROM auditoria WHERE accion = 'EXPORT_GENERADA' AND registro_id = ?",
                Long.class,
                exportacion);
        String hash = jdbc.queryForObject(
                "SELECT hash_sha256 FROM exportaciones_erp WHERE id = ?", String.class, exportacion);

        mvc.perform(get("/api/v1/auditoria/" + evento).with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accion").value("EXPORT_GENERADA"))
                .andExpect(jsonPath("$.contexto.hash").value(hash))
                .andExpect(jsonPath("$.antes").isEmpty())
                .andExpect(jsonPath("$.despues").isEmpty());
        mvc.perform(get("/api/v1/auditoria/999999999").with(UsuariosDePrueba.sesion(usuarios, "ADMIN")))
                .andExpect(status().isNotFound());
        for (String ruta :
                List.of("/api/v1/auditoria", "/api/v1/auditoria/" + evento, "/api/v1/auditoria/export.xlsx")) {
            mvc.perform(get(ruta).with(UsuariosDePrueba.sesion(usuarios, "ANALISTA")))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(get("/api/v1/auditoria")
                        .param("sort", "accion,asc")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("ORDEN_NO_PERMITIDO"));
        mvc.perform(get("/api/v1/auditoria")
                        .param("desde", "2026-12-02")
                        .param("hasta", "2026-12-01")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("CP-059-01-3 El Excel de la auditoría trae los mismos eventos que la consulta, con su contexto")
    void excel() throws Exception {
        long exportacion = exportar(conciliado().corteId());
        long analista = usuarios.asegurar("analista.pruebas@sintetico.invalid", "Prueba ANALISTA", "ANALISTA");
        String consulta = "usuarioId=" + analista + "&accion=EXPORT_GENERADA";
        int total = JsonPath.read(
                mvc.perform(get("/api/v1/auditoria?" + consulta).with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                        .andReturn()
                        .getResponse()
                        .getContentAsString(),
                "$.totalElements");

        MvcResult iniciada = mvc.perform(get("/api/v1/auditoria/export.xlsx?" + consulta)
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(request().asyncStarted())
                .andReturn();
        byte[] libro = mvc.perform(asyncDispatch(iniciada))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray();
        try (XSSFWorkbook excel = new XSSFWorkbook(new ByteArrayInputStream(libro))) {
            assertThat(excel.getSheetAt(0).getPhysicalNumberOfRows() - 1).isEqualTo(total);
            assertThat(excel.getSheetAt(0).getRow(0).getCell(0).getStringCellValue())
                    .isEqualTo("Fecha y hora");
            assertThat(excel.getSheetAt(0).getRow(1).getCell(4).getStringCellValue())
                    .isEqualTo("EXPORT_GENERADA");
            assertThat(excel.getSheetAt(0).getRow(1).getCell(7).getStringCellValue())
                    .contains("hash=");
        }
        assertThat(exportacion).isPositive();
    }

    @Test
    @DisplayName(
            "CP-059-01-6 Filtrar por fechas toma el día de Ecuador entero, de las 00:00 a las 23:59:59 aunque en UTC ya"
                    + " sea el día siguiente, y nada del día anterior ni del siguiente (AP-323)")
    void diaDeEcuador() throws Exception {
        long sistema = usuariosConsulta.idDelSistema();
        List<Long> delDia =
                List.of(evento(sistema, "2024-03-10 00:00:00-05"), evento(sistema, "2024-03-10 23:59:59.999-05"));
        evento(sistema, "2024-03-09 23:59:59.999-05");
        evento(sistema, "2024-03-10 03:00:00+00");
        evento(sistema, "2024-03-11 00:00:00-05");

        String cuerpo = mvc.perform(get("/api/v1/auditoria")
                        .param("desde", "2024-03-10")
                        .param("hasta", "2024-03-10")
                        .param("size", "500")
                        .with(UsuariosDePrueba.sesion(usuarios, "CONTADORA")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(JsonPath.<List<Number>>read(cuerpo, "$.content[*].id").stream()
                        .map(Number::longValue)
                        .toList())
                .containsExactlyInAnyOrderElementsOf(delDia);
        assertThat(JsonPath.<Number>read(cuerpo, "$.totalElements").longValue()).isEqualTo(delDia.size());
    }

    /** Un evento sintético en un momento dado, lejos de los que generan las demás pruebas. */
    private long evento(long usuario, String momento) {
        return jdbc.queryForObject(
                "INSERT INTO auditoria (usuario_id, accion, created_at)"
                        + " VALUES (?, 'EXPORT_GENERADA', CAST(? AS timestamptz)) RETURNING id",
                Long.class,
                usuario,
                momento);
    }

    private Escenario conciliado() throws Exception {
        EscenarioDeConciliacion escenarios = new EscenarioDeConciliacion(ingesta, corridas, usuariosConsulta, jdbc);
        Escenario escenario = escenarios.preparar(salida);
        escenarios.conciliar(escenario);
        return escenario;
    }

    private long bancoDelCorte(long corte) {
        return jdbc.queryForObject("SELECT banco_id FROM cortes WHERE id = ?", Long.class, corte);
    }

    private long exportar(long corte) throws Exception {
        String respuesta = mvc.perform(post("/api/v1/exportaciones")
                        .with(UsuariosDePrueba.sesion(usuarios, "ANALISTA"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"corteId\":" + corte + ",\"fechaContable\":\"2026-12-03\","
                                + "\"plantillas\":[\"CXC\"],\"confirmarParcial\":true}"))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return ((Number) JsonPath.read(respuesta, "$.archivos[0].id")).longValue();
    }
}
