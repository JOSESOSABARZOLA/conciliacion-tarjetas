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
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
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
import org.springframework.test.web.servlet.RequestBuilder;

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
@DisplayName("Histórico (SCR-016; HU-053) y exportables archivados (OPA-079)")
class HistoricoTest {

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
            "CP-053-01-1 El histórico reúne la corrida, los archivos, la exportación y el exportable del corte, con"
                    + " su corte para abrirlos, la fecha en Ecuador y sin rutas internas")
    void reuneLoDelCorte() throws Exception {
        long corte = conciliado().corteId();
        String periodo = periodo(corte);
        long exportacion = exportar(corte);
        byte[] excel = descargar("/api/v1/cortes/" + corte + "/exportables/conciliado.xlsx");

        List<Map<String, Object>> corrida = elementos("CORRIDA", periodo);
        assertThat(corrida)
                .isNotEmpty()
                .allSatisfy(elemento -> assertThat(elemento)
                        .containsEntry("corteId", (int) corte)
                        .containsEntry("depuradoAt", null));
        assertThat(corrida.getFirst().get("resumen")).asString().startsWith("Conciliación del corte " + periodo);

        Map<String, Object> exportable = elementos("EXPORTABLE", periodo).getFirst();
        assertThat(exportable).containsEntry("corteId", (int) corte).containsEntry("estado", "GENERADO");
        assertThat(exportable.get("resumen"))
                .asString()
                .startsWith("Excel de lo conciliado del periodo " + periodo)
                .doesNotContain(sha256(excel));

        Map<String, Object> archivo = elementos("EXPORTACION", null).stream()
                .filter(elemento -> ((Number) elemento.get("id")).longValue() == exportacion)
                .findFirst()
                .orElseThrow();
        assertThat(archivo)
                .containsEntry("corteId", (int) corte)
                .containsEntry("estado", "GENERADA")
                .containsEntry(
                        "fecha",
                        jdbc.queryForObject(
                                        "SELECT CAST(created_at AT TIME ZONE 'America/Guayaquil' AS date)"
                                                + " FROM exportaciones_erp WHERE id = ?",
                                        LocalDate.class,
                                        exportacion)
                                .toString());
        assertThat(archivo.get("resumen")).asString().startsWith("Archivo CXC con fecha contable 2026-12-03");

        assertThat(elementos("ARCHIVO", null))
                .anySatisfy(elemento -> assertThat(elemento).containsEntry("corteId", (int) corte));
    }

    @Test
    @DisplayName(
            "CP-053-01-2 El Excel del histórico trae lo mismo que la búsqueda; los filtros y el orden no válidos se"
                    + " rechazan")
    void excelYFiltros() throws Exception {
        long corte = conciliado().corteId();
        String periodo = periodo(corte);

        byte[] libro = descargar("/api/v1/historico/export.xlsx?tipo=CORRIDA&q=" + periodo);
        try (XSSFWorkbook excel = new XSSFWorkbook(new ByteArrayInputStream(libro))) {
            assertThat(excel.getSheetAt(0).getRow(0).getCell(0).getStringCellValue())
                    .isEqualTo("Tipo");
            assertThat(excel.getSheetAt(0).getPhysicalNumberOfRows() - 1)
                    .isEqualTo(elementos("CORRIDA", periodo).size());
            assertThat(excel.getSheetAt(0).getRow(1).getCell(1).getStringCellValue())
                    .isEqualTo("Diners Club");
        }

        for (String[] invalido :
                new String[][] {{"tipo", "OTRO"}, {"sort", "estado,asc"}, {"size", "501"}, {"desde", "2026-12-02"}}) {
            mvc.perform(get("/api/v1/historico")
                            .param(invalido[0], invalido[1])
                            .param("hasta", "2026-12-01")
                            .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(get("/api/v1/historico")
                        .param("sort", "fecha,asc")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("CP-053-01-4 Una página más allá del final llega vacía, sin error, y una búsqueda de más de 100"
            + " caracteres se rechaza en la lista y en el Excel (RC-03, RC-06; AP-245)")
    void paginaLejanaYBusquedaLarga() throws Exception {
        mvc.perform(get("/api/v1/historico")
                        .param("page", "5000000")
                        .param("size", "500")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty());
        for (String ruta : new String[] {"/api/v1/historico", "/api/v1/historico/export.xlsx"}) {
            mvc.perform(get(ruta).param("q", "x".repeat(101)).with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(get("/api/v1/historico")
                        .param("q", "x".repeat(100))
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("CP-052-01-3 Un exportable archivado se descarga tal cual, con su huella, sin volver a generarlo, y la"
            + " descarga queda auditada")
    void exportableArchivado() throws Exception {
        long corte = conciliado().corteId();
        byte[] generado = descargar("/api/v1/cortes/" + corte + "/exportables/errores.xlsx");
        long id = jdbc.queryForObject(
                "SELECT id FROM exportables_excel WHERE hash_sha256 = ? ORDER BY id DESC LIMIT 1",
                Long.class,
                sha256(generado));
        int registrados = jdbc.queryForObject("SELECT count(*) FROM exportables_excel", Integer.class);

        assertThat(descargar("/api/v1/exportables/" + id + "/archivo")).isEqualTo(generado);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM exportables_excel", Integer.class))
                .isEqualTo(registrados);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM auditoria WHERE accion = 'EXPORTABLE_DESCARGADO' AND registro_id = ?",
                        Integer.class,
                        id))
                .isEqualTo(2);
        mvc.perform(get("/api/v1/exportables/999999999/archivo").with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("AP-231 Los nombres de los usuarios, para asignar y filtrar, los ve cualquier rol y no traen correo ni"
            + " rol")
    void nombresDeUsuarios() throws Exception {
        usuarios.asegurar("contadora.pruebas@sintetico.invalid", "Prueba CONTADORA", "CONTADORA");
        String cuerpo = mvc.perform(get("/api/v1/usuarios/nombres").with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].email").doesNotExist())
                .andExpect(jsonPath("$[0].rol").doesNotExist())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(JsonPath.<List<String>>read(cuerpo, "$[*].nombre")).contains("Prueba AUDITOR", "Prueba CONTADORA");
    }

    private Escenario conciliado() throws Exception {
        EscenarioDeConciliacion escenarios = new EscenarioDeConciliacion(ingesta, corridas, usuariosConsulta, jdbc);
        Escenario escenario = escenarios.preparar(salida);
        escenarios.conciliar(escenario);
        return escenario;
    }

    private String periodo(long corte) {
        return jdbc.queryForObject(
                "SELECT fecha_desde::text || ' a ' || fecha_hasta::text FROM cortes WHERE id = ?", String.class, corte);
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

    private List<Map<String, Object>> elementos(String tipo, String texto) throws Exception {
        RequestBuilder peticion = get("/api/v1/historico")
                .param("tipo", tipo)
                .param("size", "500")
                .param("q", texto == null ? "" : texto)
                .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR"));
        String cuerpo = mvc.perform(peticion)
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return JsonPath.read(cuerpo, "$.content");
    }

    private byte[] descargar(String ruta) throws Exception {
        MvcResult iniciada = mvc.perform(get(ruta).with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(request().asyncStarted())
                .andReturn();
        return mvc.perform(asyncDispatch(iniciada))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray();
    }

    private static String sha256(byte[] contenido) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(contenido));
    }
}
