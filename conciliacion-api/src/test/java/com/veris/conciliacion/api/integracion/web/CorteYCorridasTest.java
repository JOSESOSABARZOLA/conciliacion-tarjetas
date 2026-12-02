package com.veris.conciliacion.api.integracion.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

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
    @DisplayName("CP-024-01-4 La corrida publica los términos de la ecuación en importe y su porcentaje de cruce, y la"
            + " lista de corridas la encuentra por su corte")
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
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(corrida))
                .andExpect(jsonPath("$.content[0].cuadra").value(true));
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
