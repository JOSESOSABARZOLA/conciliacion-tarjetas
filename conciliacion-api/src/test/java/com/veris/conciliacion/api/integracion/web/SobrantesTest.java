package com.veris.conciliacion.api.integracion.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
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
@DisplayName("Sobrantes (SCR-010; HU-039, HU-040)")
class SobrantesTest {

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
            "CP-039-02-1 Solo un vale sin cuadrar, sin cruce y sin cuenta por cobrar candidata se declara sobrante;"
                    + " queda registrado con su texto contable y su vale como sobrante")
    void derivarDesdeLaBandeja() throws Exception {
        Escenario escenario = conciliado();
        long sinRegistro = unError(escenario, "SIN_REGISTRO");
        long conCandidata = unError(escenario, "DIF_VALOR_CENTAVOS");
        long rechazo = unError(escenario, "RECHAZO_BANCO");

        String bandeja = mvc.perform(get("/api/v1/cortes/" + escenario.corteId() + "/errores")
                        .param("size", "100")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(JsonPath.<List<String>>read(
                        bandeja, "$.content[?(@.id == " + sinRegistro + ")].accionesDisponibles[*]"))
                .contains("DERIVAR_SOBRANTE");
        assertThat(JsonPath.<List<String>>read(
                        bandeja, "$.content[?(@.id == " + conCandidata + ")].accionesDisponibles[*]"))
                .doesNotContain("DERIVAR_SOBRANTE");

        mvc.perform(derivar("ANALISTA", conCandidata))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aplicados").isEmpty())
                .andExpect(jsonPath("$.rechazados[0].porQue").value(containsString("VF-28")));
        mvc.perform(derivar("ANALISTA", rechazo))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rechazados[0].porQue").value(containsString("sin cuadrar")));
        mvc.perform(derivar("ANALISTA", sinRegistro))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aplicados[0].estado").value("RESUELTO_SOBRANTE"));

        Map<String, Object> sobrante = jdbc.queryForMap(
                "SELECT s.id, s.estado, s.origen, s.texto_transaccion, s.valor = t.valor_bruto AS mismo_valor,"
                        + " t.estado AS vale, e.estado AS error"
                        + " FROM sobrantes s JOIN transacciones_canonicas t ON t.id = s.transaccion_id"
                        + " JOIN errores_conciliacion e ON e.id = s.error_id WHERE s.error_id = ?",
                sinRegistro);
        assertThat(sobrante)
                .containsEntry("estado", "REGISTRADO")
                .containsEntry("origen", "PERSONA")
                .containsEntry("mismo_valor", true)
                .containsEntry("vale", "SOBRANTE")
                .containsEntry("error", "RESUELTO_SOBRANTE");
        // Con la plantilla del pack de Diners (RB-23): SOBRANTE {liquidación} {lote} {referencia} {fecha}
        // {autorización}
        Map<String, Object> vale = jdbc.queryForMap(
                "SELECT t.numero_liquidacion, t.lote, t.fecha_transaccion, t.autorizacion FROM sobrantes s"
                        + " JOIN transacciones_canonicas t ON t.id = s.transaccion_id WHERE s.error_id = ?",
                sinRegistro);
        assertThat(sobrante.get("texto_transaccion"))
                .isEqualTo("SOBRANTE " + vale.get("numero_liquidacion") + " " + vale.get("lote") + " "
                        + vale.get("fecha_transaccion") + " " + vale.get("autorizacion"));
        assertThat(jdbc.queryForObject(
                        "SELECT usuario_id FROM auditoria WHERE accion = 'SOBRANTE_DERIVADO' AND registro_id = ?",
                        Long.class,
                        sobrante.get("id")))
                .isEqualTo(idDe("ANALISTA"));
    }

    @Test
    @DisplayName("CP-040-01-1 La lista de sobrantes muestra su verificación, su texto y su liquidador; derivar los"
            + " registrados es idempotente y un auditor no puede hacerlo")
    void listaYDerivar() throws Exception {
        Escenario escenario = conciliado();
        long sobrante = sobranteDe(escenario);

        mvc.perform(get("/api/v1/sobrantes")
                        .param("corteId", Long.toString(escenario.corteId()))
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(sobrante))
                .andExpect(jsonPath("$.content[0].bancoLiquidador").value("Diners Club"))
                .andExpect(jsonPath("$.content[0].estado").value("REGISTRADO"))
                .andExpect(jsonPath("$.content[0].verificacion.sinCruce").value(true))
                .andExpect(
                        jsonPath("$.content[0].verificacion.sinCuentaPorCobrar").value(true))
                .andExpect(
                        jsonPath("$.content[0].verificacion.sinPropuestaDebil").value(true))
                .andExpect(jsonPath("$.content[0].textoTransaccion").value(containsString("SOBRANTE")))
                .andExpect(jsonPath("$.content[0].numeroDiarioAx").isEmpty())
                .andExpect(jsonPath("$.content[0].transaccionId")
                        .value(jdbc.queryForObject(
                                "SELECT transaccion_id FROM sobrantes WHERE id = ?", Long.class, sobrante)))
                .andExpect(jsonPath("$.content[0].corteId").value(escenario.corteId()))
                .andExpect(jsonPath("$.content[0].estadoCorte").value("ABIERTO"));

        for (int vez = 0; vez < 2; vez++) {
            mvc.perform(post("/api/v1/sobrantes/derivar")
                            .with(UsuariosDePrueba.sesion(usuarios, "CONTADORA"))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"sobranteIds\":[" + sobrante + "]}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.derivados[0].sobranteId").value(sobrante))
                    .andExpect(jsonPath("$.derivados[0].estado").value("REGISTRADO"));
        }
        mvc.perform(post("/api/v1/sobrantes/derivar")
                        .with(UsuariosDePrueba.sesion(usuarios, "CONTADORA"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sobranteIds\":[999999999]}"))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/v1/sobrantes/derivar")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sobranteIds\":[" + sobrante + "]}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("CP-040-01-4 El sobrante de un corte cerrado lo dice en la lista general, y devolverlo a errores se"
            + " rechaza (AP-536)")
    void delCorteCerrado() throws Exception {
        Escenario escenario = conciliado();
        long sobrante = sobranteDe(escenario);
        jdbc.update(
                "UPDATE cortes SET estado = 'CERRADO', aprobado_por = ?, aprobado_at = now() WHERE id = ?",
                idDe("CONTADORA"),
                escenario.corteId());

        String lista = mvc.perform(get("/api/v1/sobrantes")
                        .param("size", "500")
                        .with(UsuariosDePrueba.sesion(usuarios, "ANALISTA")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(JsonPath.<List<String>>read(lista, "$.content[?(@.id == " + sobrante + ")].estadoCorte"))
                .containsExactly("CERRADO");
        mvc.perform(devolver(sobrante, "{\"motivo\":\"Caja encontró el registro\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("CP-039-02-2 Devolver un sobrante a errores lo anula y abre un error nuevo con el mismo motivo; no se"
            + " devuelve dos veces y el vale se puede volver a declarar")
    void devolverAErrores() throws Exception {
        Escenario escenario = conciliado();
        long sobrante = sobranteDe(escenario);

        mvc.perform(devolver(sobrante, "{}")).andExpect(status().isBadRequest());
        String nuevo = mvc.perform(devolver(sobrante, "{\"motivo\":\"Caja encontró el registro\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("ABIERTO"))
                .andExpect(jsonPath("$.motivo").value("SIN_REGISTRO"))
                .andExpect(jsonPath("$.accionesDisponibles", hasItem("DERIVAR_SOBRANTE")))
                .andReturn()
                .getResponse()
                .getContentAsString();
        long errorNuevo = ((Number) JsonPath.read(nuevo, "$.id")).longValue();

        assertThat(jdbc.queryForMap(
                        "SELECT s.estado AS sobrante, t.estado AS vale, e.origen, e.corte_id"
                                + " FROM sobrantes s JOIN transacciones_canonicas t ON t.id = s.transaccion_id"
                                + " JOIN errores_conciliacion e ON e.transaccion_id = s.transaccion_id"
                                + " WHERE s.id = ? AND e.id = ?",
                        sobrante,
                        errorNuevo))
                .containsEntry("sobrante", "ANULADO")
                .containsEntry("vale", "NO_CUADRADA")
                .containsEntry("origen", "PERSONA")
                .containsEntry("corte_id", escenario.corteId());
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM auditoria WHERE accion = 'SOBRANTE_DEVUELTO_A_ERRORES'"
                                + " AND registro_id = ?",
                        Integer.class,
                        sobrante))
                .isEqualTo(1);
        mvc.perform(devolver(sobrante, "{\"motivo\":\"Otra vez\"}")).andExpect(status().isConflict());

        mvc.perform(derivar("ANALISTA", errorNuevo))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aplicados[0].estado").value("RESUELTO_SOBRANTE"))
                .andExpect(jsonPath("$.rechazados").isEmpty());
    }

    private Escenario conciliado() throws Exception {
        EscenarioDeConciliacion escenarios = new EscenarioDeConciliacion(ingesta, corridas, usuariosConsulta, jdbc);
        Escenario escenario = escenarios.preparar(salida);
        escenarios.conciliar(escenario);
        return escenario;
    }

    /** Un sobrante declarado desde la bandeja, con el primer error sin registro del corte. */
    private long sobranteDe(Escenario escenario) throws Exception {
        long error = unError(escenario, "SIN_REGISTRO");
        mvc.perform(derivar("ANALISTA", error)).andExpect(status().isOk());
        return jdbc.queryForObject("SELECT id FROM sobrantes WHERE error_id = ?", Long.class, error);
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

    private RequestBuilder derivar(String rol, long error) {
        return post("/api/v1/errores/acciones")
                .with(UsuariosDePrueba.sesion(usuarios, rol))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"errorIds\":[" + error + "],\"accion\":\"DERIVAR_SOBRANTE\",\"parametros\":{}}");
    }

    private RequestBuilder devolver(long sobrante, String cuerpo) {
        return post("/api/v1/sobrantes/" + sobrante + "/devolver-a-errores")
                .with(UsuariosDePrueba.sesion(usuarios, "ANALISTA"))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(cuerpo);
    }
}
