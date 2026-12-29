package com.veris.conciliacion.api.integracion.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import java.util.LinkedHashMap;
import java.util.List;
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
                .containsEntry("causaSemaforo", "CON_ERRORES")
                .containsEntry("pctCruce", "73.68")
                .containsEntry("errores", abiertos)
                .containsEntry("debiles", 0)
                .containsEntry("sobrantes", 0);
        assertThat(abiertos).as("la corrida %d deja errores abiertos", corrida).isPositive();
        List<Map<String, Object>> pendiente = JsonPath.read(
                cuerpo, "$.trabajoPendiente[?(@.corteId == " + escenario.corteId() + " && @.tipo == 'ERRORES')]");
        assertThat(pendiente)
                .singleElement()
                .satisfies(trabajo -> assertThat(trabajo)
                        .containsEntry("tipo", "ERRORES")
                        .containsEntry("bancoId", (int) bancoId)
                        .containsEntry("cantidad", abiertos));
    }

    @Test
    @DisplayName("CP-050-01-16 Los cruces débiles y los sobrantes del tablero se cuentan al consultar: confirmar un"
            + " cruce o declarar un sobrante los cambia sin otra corrida (AP-536)")
    void debilesYSobrantesAlDia() throws Exception {
        EscenarioDeConciliacion escenarios = new EscenarioDeConciliacion(ingesta, corridas, usuariosConsulta, jdbc);
        Escenario escenario = escenarios.preparar(salida);
        escenarios.cargarReporteConNovedadesDeCaja(escenario);
        escenarios.conciliar(escenario);
        assertThat(tarjeta(escenario)).containsEntry("debiles", 1).containsEntry("sobrantes", 0);
        assertThat(pendientes(escenario)).containsEntry("DEBILES", 1);

        long match = jdbc.queryForObject(
                "SELECT m.id FROM matches m JOIN transacciones_canonicas t ON t.id = m.transaccion_id"
                        + " WHERE t.corte_id = ? AND m.estado = 'PROPUESTO'",
                Long.class,
                escenario.corteId());
        mvc.perform(post("/api/v1/matches/" + match + "/confirmar")
                        .with(UsuariosDePrueba.sesion(usuarios, "ANALISTA"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk());
        long error = jdbc.queryForObject(
                "SELECT min(id) FROM errores_conciliacion WHERE corte_id = ? AND motivo = 'SIN_REGISTRO'",
                Long.class,
                escenario.corteId());
        mvc.perform(post("/api/v1/errores/acciones")
                        .with(UsuariosDePrueba.sesion(usuarios, "ANALISTA"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"errorIds\":[" + error + "],\"accion\":\"DERIVAR_SOBRANTE\",\"parametros\":{}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aplicados.length()").value(1));

        assertThat(tarjeta(escenario)).containsEntry("debiles", 0).containsEntry("sobrantes", 1);
        assertThat(pendientes(escenario)).doesNotContainKey("DEBILES");
    }

    @Test
    @DisplayName("CP-050-01-17 El trabajo pendiente trae las liquidaciones por decidir y sin pago, con los números de"
            + " la tarjeta y antes que los errores (AP-536)")
    void liquidacionesPendientes() throws Exception {
        EscenarioDeConciliacion escenarios = new EscenarioDeConciliacion(ingesta, corridas, usuariosConsulta, jdbc);
        Escenario escenario = escenarios.preparar(salida);
        escenarios.prepararElCorte(escenario);
        escenarios.cargarEstadoDeCuenta(escenario);
        mvc.perform(post("/api/v1/cortes/" + escenario.corteId() + "/estado-cuenta/cruzar")
                        .with(UsuariosDePrueba.sesion(usuarios, "ANALISTA"))
                        .with(csrf()))
                .andExpect(status().isOk());

        Map<String, Object> semaforo = JsonPath.read(tarjeta(escenario), "$.estadoCuenta.semaforo");
        int amarillo = (int) semaforo.get("amarillo");
        int rojo = (int) semaforo.get("rojo");
        assertThat(amarillo).isPositive();
        assertThat(rojo).isPositive();
        assertThat(pendientes(escenario))
                .containsEntry("LIQUIDACIONES_POR_DECIDIR", amarillo)
                .containsEntry("LIQUIDACIONES_SIN_PAGO", rojo);
        assertThat(List.copyOf(pendientes(escenario).keySet()))
                .startsWith("LIQUIDACIONES_POR_DECIDIR", "LIQUIDACIONES_SIN_PAGO");
    }

    private String tablero(Escenario escenario) throws Exception {
        LocalDate desde = jdbc.queryForObject(
                "SELECT fecha_desde FROM cortes WHERE id = ?", LocalDate.class, escenario.corteId());
        return mvc.perform(get("/api/v1/dashboard")
                        .param("semana", desde.toString())
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
    }

    private Map<String, Object> tarjeta(Escenario escenario) throws Exception {
        List<Map<String, Object>> tarjetas =
                JsonPath.read(tablero(escenario), "$.tarjetas[?(@.corteId == " + escenario.corteId() + ")]");
        return tarjetas.getFirst();
    }

    /** La cantidad de cada tipo de trabajo pendiente del corte, en el orden en que llega. */
    private Map<String, Integer> pendientes(Escenario escenario) throws Exception {
        List<Map<String, Object>> pendientes =
                JsonPath.read(tablero(escenario), "$.trabajoPendiente[?(@.corteId == " + escenario.corteId() + ")]");
        Map<String, Integer> porTipo = new LinkedHashMap<>();
        pendientes.forEach(uno -> porTipo.put((String) uno.get("tipo"), (Integer) uno.get("cantidad")));
        return porTipo;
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
