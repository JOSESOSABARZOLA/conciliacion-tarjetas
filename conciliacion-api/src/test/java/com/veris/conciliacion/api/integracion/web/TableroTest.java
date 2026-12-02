package com.veris.conciliacion.api.integracion.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.empty;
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
import java.time.LocalDate;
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
@DisplayName("Tablero por banco (SCR-002, HU-050)")
class TableroTest {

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
            "CP-050-01-1 El tablero muestra el corte de la semana con su cruce, sus errores y su trabajo pendiente,"
                    + " y sus cifras coinciden con las de la conciliación")
    void corteDeLaSemana() throws Exception {
        EscenarioDeConciliacion escenarios = new EscenarioDeConciliacion(ingesta, corridas, usuariosConsulta, jdbc);
        Escenario escenario = escenarios.preparar(salida);
        long corrida = escenarios.conciliar(escenario);
        Map<String, Object> corte = jdbc.queryForMap(
                "SELECT banco_id, fecha_desde, fecha_hasta FROM cortes WHERE id = ?", escenario.corteId());
        long bancoId = ((Number) corte.get("banco_id")).longValue();
        LocalDate desde = ((java.sql.Date) corte.get("fecha_desde")).toLocalDate();
        int abiertos = jdbc.queryForObject(
                "SELECT count(*) FROM errores_conciliacion WHERE corte_id = ?"
                        + " AND estado NOT IN ('RESUELTO_MATCH','RESUELTO_SOBRANTE','DESCARTADO')",
                Integer.class,
                escenario.corteId());

        String cuerpo = mvc.perform(get("/api/v1/dashboard")
                        .param("semana", desde.plusDays(2).toString())
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.alertas", empty()))
                .andReturn()
                .getResponse()
                .getContentAsString();

        List<Map<String, Object>> tarjetas = JsonPath.read(cuerpo, "$.tarjetas[?(@.bancoId == " + bancoId + ")]");
        assertThat(tarjetas).hasSize(1);
        assertThat(tarjetas.getFirst())
                .containsEntry("corteId", (int) escenario.corteId())
                .containsEntry("estadoCorte", "ABIERTO")
                .containsEntry("fechaDesde", desde.toString())
                .containsEntry("fechaHasta", corte.get("fecha_hasta").toString())
                .containsEntry("semaforo", "AMARILLO")
                .containsEntry("pctCruce", "73.68")
                .containsEntry("errores", abiertos)
                .containsEntry("debiles", 0)
                .containsEntry("sobrantes", 0);
        assertThat(abiertos).as("la corrida %d deja errores abiertos", corrida).isPositive();
        List<Map<String, Object>> pendiente =
                JsonPath.read(cuerpo, "$.trabajoPendiente[?(@.corteId == " + escenario.corteId() + ")]");
        assertThat(pendiente)
                .singleElement()
                .satisfies(trabajo -> assertThat(trabajo)
                        .containsEntry("tipo", "ERRORES")
                        .containsEntry("bancoId", (int) bancoId)
                        .containsEntry("cantidad", abiertos));
    }

    @Test
    @DisplayName("CP-050-01-8 Una semana sin cortes no muestra tarjetas ni trabajo pendiente")
    void semanaSinCortes() throws Exception {
        mvc.perform(get("/api/v1/dashboard")
                        .param("semana", "2001-01-03")
                        .with(UsuariosDePrueba.sesion(usuarios, "ANALISTA")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tarjetas", empty()))
                .andExpect(jsonPath("$.trabajoPendiente", empty()))
                .andExpect(jsonPath("$.alertas", empty()));
    }

    @Test
    @DisplayName("CP-050-01-9 Una semana que no es una fecha es una petición inválida")
    void semanaInvalida() throws Exception {
        mvc.perform(get("/api/v1/dashboard")
                        .param("semana", "no-es-fecha")
                        .with(UsuariosDePrueba.sesion(usuarios, "CONTADORA")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("PETICION_INVALIDA"));
    }
}
