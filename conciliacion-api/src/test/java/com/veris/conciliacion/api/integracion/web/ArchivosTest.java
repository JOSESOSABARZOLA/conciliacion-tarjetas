package com.veris.conciliacion.api.integracion.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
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
@DisplayName("Archivos recibidos: lista, descarga y anulación (SCR-003, SCR-004)")
class ArchivosTest {

    private static final String MOTIVO = "{\"motivo\": \"Se cargó la semana equivocada\"}";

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

    private EscenarioDeConciliacion escenarios() {
        return new EscenarioDeConciliacion(ingesta, corridas, usuariosConsulta, jdbc);
    }

    @Test
    @DisplayName(
            "CP-002-01-3 La lista muestra cada archivo con su estado, sus totales, quién lo cargó y qué corridas lo"
                    + " usaron; los campos sin valor van nulos")
    void lista() throws Exception {
        Escenario escenario = escenarios().preparar(salida);
        long corrida = escenarios().conciliar(escenario);

        String cuerpo = mvc.perform(get("/api/v1/archivos")
                        .param("tipo", "PARTIDAS_ABIERTAS_ERP")
                        .param("size", "500")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        List<Map<String, Object>> reporte = JsonPath.read(cuerpo, "$.content[?(@.id == " + escenario.reporte() + ")]");
        assertThat(reporte).singleElement().satisfies(archivo -> {
            assertThat(archivo)
                    .containsEntry("tipo", "PARTIDAS_ABIERTAS_ERP")
                    .containsEntry("estado", "PROCESADO")
                    .containsEntry("bancoId", null)
                    .containsEntry("archivoPadreId", null)
                    .containsEntry("descargaRpaId", null)
                    .containsEntry("errorDetalle", null)
                    .containsEntry("nombreOriginal", "reporte-bc.xlsx");
            assertThat((String) archivo.get("totalMonto")).matches("\\d+\\.\\d{2}");
            assertThat((String) archivo.get("cargadoPor")).isNotBlank();
            assertThat((List<Object>) archivo.get("corridaIds")).containsExactly((Object) (int) corrida);
        });
        assertThat(JsonPath.<List<String>>read(cuerpo, "$.content[*].tipo")).containsOnly("PARTIDAS_ABIERTAS_ERP");
    }

    @Test
    @DisplayName("CP-002-01-4 El original se descarga tal como llegó, con su nombre")
    void descarga() throws Exception {
        Escenario escenario = escenarios().preparar(salida);
        long tamano = jdbc.queryForObject(
                "SELECT tamano_bytes FROM archivos_ingestados WHERE id = ?", Long.class, escenario.reporte());

        // La descarga va en streaming: termina en un segundo despacho, asíncrono
        MvcResult iniciada = mvc.perform(get("/api/v1/archivos/" + escenario.reporte() + "/contenido")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(request().asyncStarted())
                .andReturn();
        byte[] contenido = mvc.perform(asyncDispatch(iniciada))
                .andExpect(status().isOk())
                .andExpect(
                        header().string("Content-Disposition", org.hamcrest.Matchers.containsString("reporte-bc.xlsx")))
                .andReturn()
                .getResponse()
                .getContentAsByteArray();

        assertThat(contenido).hasSize((int) tamano);
        mvc.perform(get("/api/v1/archivos/999999999/contenido").with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName(
            "AP-219 Anular una entrega anula también sus Excel, con el motivo en la auditoría, y no se anula dos veces")
    void anularEntrega() throws Exception {
        Escenario escenario = escenarios().preparar(salida);

        mvc.perform(post("/api/v1/archivos/" + escenario.zip() + "/anular")
                        .with(UsuariosDePrueba.sesion(usuarios, "ANALISTA"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(MOTIVO))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("ANULADO"));
        mvc.perform(post("/api/v1/archivos/" + escenario.zip() + "/anular")
                        .with(UsuariosDePrueba.sesion(usuarios, "ANALISTA"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(MOTIVO))
                .andExpect(status().isConflict());

        assertThat(jdbc.queryForList(
                        "SELECT DISTINCT estado FROM archivos_ingestados WHERE archivo_padre_id = ?",
                        String.class,
                        escenario.zip()))
                .containsExactly("ANULADO");
        int anulados = jdbc.queryForObject(
                "SELECT count(*) FROM archivos_ingestados WHERE id = ? OR archivo_padre_id = ?",
                Integer.class,
                escenario.zip(),
                escenario.zip());
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM auditoria WHERE accion = 'ARCHIVO_ANULADO'"
                                + " AND contexto ->> 'anulado_con' = ? AND contexto ->> 'motivo' = ?",
                        Integer.class,
                        Long.toString(escenario.zip()),
                        "Se cargó la semana equivocada"))
                .isEqualTo(anulados);
    }

    @Test
    @DisplayName(
            "AP-219 No se anula lo que ya usó una corrida completada, ni sin motivo, ni con otro rol; un orden desconocido es inválido")
    void anulacionesRechazadas() throws Exception {
        Escenario escenario = escenarios().preparar(salida);
        escenarios().conciliar(escenario);

        mvc.perform(post("/api/v1/archivos/" + escenario.reporte() + "/anular")
                        .with(UsuariosDePrueba.sesion(usuarios, "CONTADORA"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(MOTIVO))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("TRANSICION_INVALIDA"));
        mvc.perform(post("/api/v1/archivos/" + escenario.reporte() + "/anular")
                        .with(UsuariosDePrueba.sesion(usuarios, "ANALISTA"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"motivo\": \"  \"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/archivos/" + escenario.reporte() + "/anular")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(MOTIVO))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/archivos")
                        .param("sort", "tamano,asc")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isBadRequest());
    }
}
