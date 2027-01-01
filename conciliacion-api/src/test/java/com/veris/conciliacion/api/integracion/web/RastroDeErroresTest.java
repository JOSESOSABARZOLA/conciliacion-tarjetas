package com.veris.conciliacion.api.integracion.web;

import static org.assertj.core.api.Assertions.assertThat;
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

/**
 * El rastro de un error de la bandeja de punta a punta (SCR-008; OPA-081; HU-040, HU-051; AP-276) sobre PostgreSQL
 * 18.7 real. Datos sintéticos.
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
@AutoConfigureMockMvc
@DisplayName("Rastro de un error (SCR-008; HU-040, HU-051)")
class RastroDeErroresTest {

    private static final String ANALISTA = "ANALISTA";
    private static final String AUDITOR = "AUDITOR";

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
            "CP-051-01-2 El rastro de una colisión dice de dónde viene el vale, con su registro tal como llegó; con"
                    + " qué lo buscó el motor; y sus dos cuentas por cobrar candidatas; quien solo consulta también lo ve")
    void rastroDeUnaColision() throws Exception {
        Escenario escenario = conciliado(false);
        long error = unError(escenario, "COLISION");
        long corrida =
                jdbc.queryForObject("SELECT corrida_id FROM errores_conciliacion WHERE id = ?", Long.class, error);
        Map<String, Object> vale = jdbc.queryForMap(
                "SELECT t.nro_linea, t.numero_liquidacion FROM errores_conciliacion e"
                        + " JOIN transacciones_canonicas t ON t.id = e.transaccion_id WHERE e.id = ?",
                error);

        String rastro = mvc.perform(get(rastro(error)).with(UsuariosDePrueba.sesion(usuarios, AUDITOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.error.motivo").value("COLISION"))
                .andExpect(jsonPath("$.error.etiqueta").value("Más de una cuenta por cobrar posible"))
                .andExpect(jsonPath("$.error.corridaId").value(corrida))
                .andExpect(jsonPath("$.origen.entrega.nombre").value("entrega.zip"))
                .andExpect(jsonPath("$.origen.fila").value(vale.get("nro_linea")))
                .andExpect(jsonPath("$.origen.liquidacion").value(vale.get("numero_liquidacion")))
                .andExpect(jsonPath("$.busqueda.corridaId").value(corrida))
                .andExpect(jsonPath("$.busqueda.reporteAx.nombre").value("reporte-bc.xlsx"))
                .andExpect(jsonPath("$.busqueda.niveles[0].nivel").value("vale-cxc"))
                .andExpect(jsonPath("$.busqueda.niveles[0].conConfirmacion").value(false))
                .andExpect(jsonPath("$.busqueda.niveles[1].conConfirmacion").value(false))
                .andExpect(jsonPath("$.candidatas.length()").value(2))
                .andExpect(jsonPath("$.candidatas[0].asiento").isString())
                .andExpect(jsonPath("$.candidatas[0].noCoinciden.length()").value(0))
                .andExpect(jsonPath("$.candidatas[0].cruzadaConOtroVale").value(false))
                .andExpect(jsonPath("$.parecidas.length()").value(0))
                .andExpect(jsonPath("$.historia[0].accion").value("Abierto por la corrida " + corrida))
                .andExpect(jsonPath("$.historia[0].quien").isEmpty())
                .andReturn()
                .getResponse()
                .getContentAsString();

        List<String> campos = JsonPath.read(rastro, "$.origen.recibido[*].campo");
        assertThat(campos)
                .as("el registro tal como llegó, con el campo al que va cada columna")
                .contains("lote", "voucher", "autorizacion");
        List<String> llaves = JsonPath.read(rastro, "$.busqueda.niveles[0].llaves");
        assertThat(llaves).containsExactly("lote", "voucher", "autorizacion");
    }

    @Test
    @DisplayName("CP-051-01-3 Un error sin registro muestra las cuentas por cobrar parecidas, con lo que no coincide;"
            + " el que no tiene ninguna, ninguna (D-T1)")
    void parecidasDeUnSinRegistro() throws Exception {
        Escenario escenario = conciliado(true);
        List<Long> sinRegistro = jdbc.queryForList(
                "SELECT id FROM errores_conciliacion WHERE corte_id = ? AND motivo = 'SIN_REGISTRO' ORDER BY id",
                Long.class,
                escenario.corteId());
        assertThat(sinRegistro).hasSize(2);

        List<Integer> parecidas = new java.util.ArrayList<>();
        for (long error : sinRegistro) {
            String rastro = mvc.perform(get(rastro(error)).with(UsuariosDePrueba.sesion(usuarios, ANALISTA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.candidatas.length()").value(0))
                    .andReturn()
                    .getResponse()
                    .getContentAsString();
            List<Object> suyas = JsonPath.read(rastro, "$.parecidas");
            parecidas.add(suyas.size());
            if (!suyas.isEmpty()) {
                List<String> noCoinciden = JsonPath.read(rastro, "$.parecidas[0].noCoinciden");
                assertThat(noCoinciden).containsExactly("autorizacion", "valor");
                assertThat((Boolean) JsonPath.read(rastro, "$.parecidas[0].cruzadaConOtroVale"))
                        .isFalse();
            }
        }
        assertThat(parecidas).containsExactlyInAnyOrder(0, 1);
    }

    @Test
    @DisplayName("CP-040-01-3 La historia de un error dice quién lo tomó para investigar, a quién lo asignó y cada"
            + " reproceso; la búsqueda es la del último reproceso; un error inexistente no tiene rastro")
    void historia() throws Exception {
        Escenario escenario = conciliado(false);
        long error = unError(escenario, "SIN_REGISTRO");
        long contadora = usuarios.asegurar("contadora.pruebas@sintetico.invalid", "Prueba CONTADORA", "CONTADORA");

        mvc.perform(patch("/api/v1/errores/" + error)
                        .with(UsuariosDePrueba.sesion(usuarios, ANALISTA))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"asignadoA\":" + contadora + "}"))
                .andExpect(status().isOk());
        String lanzado = mvc.perform(post("/api/v1/cortes/" + escenario.corteId() + "/reproceso")
                        .with(UsuariosDePrueba.sesion(usuarios, ANALISTA))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isAccepted())
                .andReturn()
                .getResponse()
                .getContentAsString();
        long reproceso = ((Number) JsonPath.read(lanzado, "$.corridaId")).longValue();
        escenarios().esperar(reproceso);

        String rastro = mvc.perform(get(rastro(error)).with(UsuariosDePrueba.sesion(usuarios, ANALISTA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.error.intentosReproceso").value(1))
                .andExpect(jsonPath("$.busqueda.corridaId").value(reproceso))
                .andReturn()
                .getResponse()
                .getContentAsString();
        List<String> acciones = JsonPath.read(rastro, "$.historia[*].accion");
        List<String> detalles = JsonPath.read(rastro, "$.historia[*].detalle");
        List<String> quienes = JsonPath.read(rastro, "$.historia[*].quien");
        assertThat(acciones.getFirst()).startsWith("Abierto por la corrida ");
        assertThat(acciones).contains("Error marcado para investigación", "Error reprocesado");
        assertThat(detalles).contains("Asignado a Prueba CONTADORA", "Corrida " + reproceso);
        assertThat(quienes).contains("Prueba " + ANALISTA);

        mvc.perform(get(rastro(999_999_999L)).with(UsuariosDePrueba.sesion(usuarios, ANALISTA)))
                .andExpect(status().isNotFound());
    }

    private EscenarioDeConciliacion escenarios() {
        return new EscenarioDeConciliacion(ingesta, corridas, usuariosConsulta, jdbc);
    }

    /** La entrega sintética conciliada; con o sin una cuenta por cobrar parecida para un vale sin registro. */
    private Escenario conciliado(boolean conParecida) throws Exception {
        EscenarioDeConciliacion escenarios = escenarios();
        Escenario escenario = escenarios.preparar(salida);
        if (conParecida) {
            escenarios.cargarReporteConUnaParecida(escenario);
        }
        escenarios.conciliar(escenario);
        return escenario;
    }

    private long unError(Escenario escenario, String motivo) {
        return jdbc.queryForObject(
                "SELECT min(id) FROM errores_conciliacion WHERE corte_id = ? AND motivo = ?",
                Long.class,
                escenario.corteId(),
                motivo.toUpperCase(Locale.ROOT));
    }

    private static String rastro(long error) {
        return "/api/v1/errores/" + error + "/rastro";
    }
}
