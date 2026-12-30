package com.veris.conciliacion.api.integracion.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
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
 * El detalle de un voucher de punta a punta (SCR-007; OPA-086; HU-051; AP-302) sobre PostgreSQL 18.7 real. Datos
 * sintéticos. Las cifras se comparan con lo guardado: el detalle no calcula nada.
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
@DisplayName("Detalle de un voucher (SCR-007; HU-051)")
class DetalleDeVoucherTest {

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
            "CP-051-01-5 Un vale conciliado muestra contra qué cuenta por cobrar cruzó y con qué regla, cómo llegó,"
                    + " lo que cambió al normalizarlo, sus cálculos con la versión del pack y su historia; OPA-022 da su id;"
                    + " quien solo consulta también lo ve")
    void valeConciliado() throws Exception {
        Escenario escenario = conNovedades();
        Map<String, Object> cruce = jdbc.queryForMap(
                "SELECT m.transaccion_id, m.corrida_id, p.asiento_erp, t.valor_bruto::text AS valor"
                        + " FROM matches m JOIN transacciones_canonicas t ON t.id = m.transaccion_id"
                        + " JOIN partidas_abiertas_erp p ON p.id = m.partida_erp_id"
                        + " WHERE t.corte_id = ? AND m.tipo = 'EXACTO' AND m.estado = 'CONFIRMADO'"
                        + " ORDER BY m.id LIMIT 1",
                escenario.corteId());
        long vale = ((Number) cruce.get("transaccion_id")).longValue();
        long corrida = ((Number) cruce.get("corrida_id")).longValue();

        String detalle = mvc.perform(get(detalle(vale)).with(UsuariosDePrueba.sesion(usuarios, AUDITOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.vale.transaccionId").value(vale))
                .andExpect(jsonPath("$.vale.corteId").value(escenario.corteId()))
                .andExpect(jsonPath("$.vale.valor").value(cruce.get("valor")))
                .andExpect(jsonPath("$.vale.estado").value("CONCILIADA"))
                .andExpect(jsonPath("$.origen.transaccionId").value(vale))
                .andExpect(jsonPath("$.origen.entrega.nombre").value("entrega.zip"))
                .andExpect(jsonPath("$.cruce.tipo").value("EXACTO"))
                .andExpect(jsonPath("$.cruce.estado").value("CONFIRMADO"))
                .andExpect(jsonPath("$.cruce.regla").value("vale-cxc"))
                .andExpect(jsonPath("$.cruce.corridaId").value(corrida))
                .andExpect(jsonPath("$.cruce.cuentaPorCobrar.asiento").value(cruce.get("asiento_erp")))
                .andExpect(jsonPath("$.cruce.diferenciaValor").value("0.00"))
                .andExpect(jsonPath("$.cruce.confirmadoPor").isEmpty())
                .andExpect(jsonPath("$.error").isEmpty())
                .andExpect(jsonPath("$.sobrante").isEmpty())
                .andExpect(jsonPath("$.documentoDelErp").isEmpty())
                .andExpect(jsonPath("$.historia[0].accion").value("Recibido"))
                .andReturn()
                .getResponse()
                .getContentAsString();

        List<String> campos = JsonPath.read(detalle, "$.origen.recibido[*].campo");
        assertThat(campos).as("el registro tal como llegó").contains("lote", "voucher", "autorizacion");
        List<String> acciones = JsonPath.read(detalle, "$.historia[*].accion");
        assertThat(acciones).contains("Cruzado por la corrida " + corrida);

        List<String> cambiados = JsonPath.read(detalle, "$.cambios[*].campo");
        assertThat(cambiados)
                .as("cada campo que una transformación cambió, como lo guardó la ingesta")
                .containsExactlyInAnyOrderElementsOf(jdbc.queryForList(
                        "SELECT jsonb_object_keys(valores_originales) FROM transacciones_canonicas WHERE id = ?",
                        String.class,
                        vale));

        List<Map<String, Object>> guardados = jdbc.queryForList(
                "SELECT c.concepto, c.valor::text AS valor, co.pack_version FROM calculos c"
                        + " JOIN corridas co ON co.id = c.corrida_id WHERE c.transaccion_id = ? AND c.vigente"
                        + " ORDER BY c.concepto",
                vale);
        assertThat(guardados).as("el escenario calcula el vale").isNotEmpty();
        List<Map<String, Object>> calculos = JsonPath.read(detalle, "$.calculos");
        assertThat(calculos).hasSameSizeAs(guardados);
        for (int i = 0; i < guardados.size(); i++) {
            assertThat(calculos.get(i))
                    .containsEntry("concepto", guardados.get(i).get("concepto"))
                    .containsEntry("valor", guardados.get(i).get("valor"))
                    .containsEntry("packVersion", guardados.get(i).get("pack_version"));
        }

        String lista = mvc.perform(get("/api/v1/cortes/" + escenario.corteId() + "/transacciones")
                        .param("size", "200")
                        .with(UsuariosDePrueba.sesion(usuarios, AUDITOR)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        List<Number> ids = JsonPath.read(lista, "$.content[*].transaccionId");
        assertThat(ids.stream().map(Number::longValue))
                .as("OPA-022 da el id de cada vale")
                .contains(vale);
    }

    @Test
    @DisplayName("CP-051-01-6 Un cruce propuesto que confirma una persona muestra su regla, quién lo confirmó y cuándo,"
            + " y en la historia la propuesta de la corrida y la confirmación")
    void cruceConfirmadoPorUnaPersona() throws Exception {
        EscenarioDeConciliacion escenarios = escenarios();
        Escenario escenario = escenarios.preparar(salida);
        escenarios.cargarReporteConOtraFecha(escenario, 1);
        escenarios.conciliar(escenario);
        Map<String, Object> propuesto = jdbc.queryForMap(
                "SELECT m.id, m.transaccion_id, m.corrida_id FROM matches m"
                        + " JOIN transacciones_canonicas t ON t.id = m.transaccion_id"
                        + " WHERE t.corte_id = ? AND m.estado = 'PROPUESTO' ORDER BY m.id LIMIT 1",
                escenario.corteId());
        long match = ((Number) propuesto.get("id")).longValue();
        long vale = ((Number) propuesto.get("transaccion_id")).longValue();

        mvc.perform(get(detalle(vale)).with(UsuariosDePrueba.sesion(usuarios, ANALISTA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cruce.tipo").value("DEBIL"))
                .andExpect(jsonPath("$.cruce.estado").value("PROPUESTO"))
                .andExpect(jsonPath("$.cruce.regla").value("vale-cxc"))
                .andExpect(jsonPath("$.cruce.confirmadoPor").isEmpty());
        mvc.perform(post("/api/v1/matches/" + match + "/confirmar")
                        .with(csrf())
                        .with(UsuariosDePrueba.sesion(usuarios, ANALISTA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk());

        String detalle = mvc.perform(get(detalle(vale)).with(UsuariosDePrueba.sesion(usuarios, ANALISTA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cruce.matchId").value(match))
                .andExpect(jsonPath("$.cruce.estado").value("CONFIRMADO"))
                .andExpect(jsonPath("$.cruce.confirmadoPor").value("Prueba " + ANALISTA))
                .andExpect(jsonPath("$.cruce.confirmadoAt").isString())
                .andExpect(jsonPath("$.cruce.observacion").isEmpty())
                .andReturn()
                .getResponse()
                .getContentAsString();

        List<String> acciones = JsonPath.read(detalle, "$.historia[*].accion");
        assertThat(acciones)
                .containsSubsequence(
                        "Recibido", "Propuesto por la corrida " + propuesto.get("corrida_id"), "Confirmó el cruce");
        List<String> quienes = JsonPath.read(detalle, "$.historia[?(@.accion == 'Confirmó el cruce')].quien");
        assertThat(quienes).containsExactly("Prueba " + ANALISTA);
    }

    @Test
    @DisplayName("CP-051-01-14 El cruce dice qué datos exigía su regla, en el orden del pack, y qué datos del vale no"
            + " coinciden con la cuenta por cobrar, comparados normalizados")
    void llavesYLoQueNoCoincide() throws Exception {
        Escenario escenario = conNovedades();
        Map<String, Object> exacto = cruceDel(escenario, "vale-cxc");
        Map<String, Object> segundo = cruceDel(escenario, "vale-cxc-por-fecha");

        String deExacto = mvc.perform(get(detalle(((Number) exacto.get("transaccion_id")).longValue()))
                        .with(UsuariosDePrueba.sesion(usuarios, AUDITOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cruce.regla").value("vale-cxc"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(JsonPath.<List<String>>read(deExacto, "$.cruce.llaves"))
                .containsExactly("lote", "voucher", "autorizacion");
        assertThat(JsonPath.<List<String>>read(deExacto, "$.cruce.noCoinciden"))
                .as("las llaves del nivel exacto coinciden")
                .doesNotContain("lote", "voucher", "autorizacion")
                .containsExactlyElementsOf(distintos(exacto));

        String delSegundo = mvc.perform(get(detalle(((Number) segundo.get("transaccion_id")).longValue()))
                        .with(UsuariosDePrueba.sesion(usuarios, ANALISTA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cruce.regla").value("vale-cxc-por-fecha"))
                .andExpect(jsonPath("$.cruce.estado").value("CONFIRMADO"))
                .andExpect(jsonPath("$.cruce.confirmadoPor").isEmpty())
                .andExpect(jsonPath("$.cruce.observacion").value(startsWith("La autorización no coincide (")))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(JsonPath.<List<String>>read(delSegundo, "$.cruce.llaves"))
                .as("el total del vale es el valor y su fecha, la fecha")
                .containsExactly("lote", "voucher", "valor", "fecha");
        assertThat(JsonPath.<List<String>>read(delSegundo, "$.cruce.noCoinciden"))
                .as("el segundo nivel cruza lo que el primero no pudo: la autorización no coincide")
                .contains("autorizacion")
                .containsExactlyElementsOf(distintos(segundo));
    }

    /** El primer cruce vivo de esa regla en el corte, con lo que la base dice que difiere, por separado del servicio. */
    private Map<String, Object> cruceDel(Escenario escenario, String regla) {
        return jdbc.queryForMap(
                "SELECT m.transaccion_id,"
                        + " t.lote IS DISTINCT FROM p.lote AS lote,"
                        + " t.voucher IS DISTINCT FROM p.voucher AS voucher,"
                        + " t.autorizacion IS DISTINCT FROM p.autorizacion AS autorizacion,"
                        + " t.fecha_transaccion IS DISTINCT FROM p.fecha AS fecha,"
                        + " t.valor_bruto <> p.valor AS valor"
                        + " FROM matches m JOIN transacciones_canonicas t ON t.id = m.transaccion_id"
                        + " JOIN partidas_abiertas_erp p ON p.id = m.partida_erp_id"
                        + " WHERE t.corte_id = ? AND m.regla_aplicada = ? AND m.estado IN ('PROPUESTO', 'CONFIRMADO')"
                        + " ORDER BY m.id LIMIT 1",
                escenario.corteId(),
                regla);
    }

    private static List<String> distintos(Map<String, Object> cruce) {
        return List.of("lote", "voucher", "autorizacion", "fecha", "valor").stream()
                .filter(dato -> Boolean.TRUE.equals(cruce.get(dato)))
                .toList();
    }

    @Test
    @DisplayName("CP-051-01-7 Un vale con error lo nombra con su motivo, para ir a su rastro, y su historia dice quién"
            + " abrió el error; un voucher que no existe da 404")
    void valeConError() throws Exception {
        EscenarioDeConciliacion escenarios = escenarios();
        Escenario escenario = escenarios.preparar(salida);
        escenarios.conciliar(escenario);
        Map<String, Object> error = jdbc.queryForMap(
                "SELECT id, transaccion_id, corrida_id FROM errores_conciliacion"
                        + " WHERE corte_id = ? AND motivo = 'SIN_REGISTRO' ORDER BY id LIMIT 1",
                escenario.corteId());
        long vale = ((Number) error.get("transaccion_id")).longValue();

        String detalle = mvc.perform(get(detalle(vale)).with(UsuariosDePrueba.sesion(usuarios, ANALISTA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.error.errorId").value(error.get("id")))
                .andExpect(jsonPath("$.error.motivo").value("SIN_REGISTRO"))
                .andExpect(jsonPath("$.error.etiqueta").isString())
                .andExpect(jsonPath("$.cruce").isEmpty())
                .andReturn()
                .getResponse()
                .getContentAsString();
        List<String> acciones = JsonPath.read(detalle, "$.historia[*].accion");
        assertThat(acciones).containsSubsequence("Recibido", "Abierto por la corrida " + error.get("corrida_id"));

        mvc.perform(get(detalle(999_999_999L)).with(UsuariosDePrueba.sesion(usuarios, ANALISTA)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.codigo").value("RECURSO_NO_ENCONTRADO"));
    }

    private EscenarioDeConciliacion escenarios() {
        return new EscenarioDeConciliacion(ingesta, corridas, usuariosConsulta, jdbc);
    }

    /** Una entrega conciliada con el reporte de las novedades de caja: cruces de los dos niveles. */
    private Escenario conNovedades() throws Exception {
        EscenarioDeConciliacion escenarios = escenarios();
        Escenario escenario = escenarios.preparar(salida);
        escenarios.cargarReporteConNovedadesDeCaja(escenario);
        escenarios.conciliar(escenario);
        return escenario;
    }

    private static String detalle(long vale) {
        return "/api/v1/transacciones/" + vale;
    }
}
