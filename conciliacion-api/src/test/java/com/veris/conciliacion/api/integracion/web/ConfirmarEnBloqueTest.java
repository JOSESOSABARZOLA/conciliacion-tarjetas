package com.veris.conciliacion.api.integracion.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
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
import com.veris.conciliacion.api.sinteticos.GeneradorDeSinteticos;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaService;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaService;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;

/**
 * Confirmar en bloque las liquidaciones que cuadran al centavo (OPA-087; DEC-070; RB-49; AP-372): solo las de un cruce
 * propuesto, un solo crédito y diferencia cero; todo o nada.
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
@DisplayName("Confirmar en bloque las liquidaciones que cuadran (SCR-011; HU-041; CA-041-05)")
class ConfirmarEnBloqueTest {

    private static final String EN_BLOQUE = "CRUCES_BANCARIOS_CONFIRMADOS_EN_BLOQUE";
    private static final String REVISADO = "{\"revisado\":true}";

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

    @Autowired
    private DataSource baseDeDatos;

    @TempDir
    private Path salida;

    @Test
    @DisplayName("CP-041-05-1 Sin elegir, se confirman en un solo acto todas las que cuadran al centavo: cada una"
            + " conciliada con el banco como al confirmarla sola, con su evento marcado en bloque, y un evento del acto"
            + " con el conteo, el monto y la declaración; la de varias acreditaciones no entra")
    void todasLasQueCuadran() throws Exception {
        Escenario escenario = cruzado(true);
        List<String> liquidaciones = liquidaciones(escenario);
        BigDecimal monto = esperado(escenario, liquidaciones.get(0)).add(esperado(escenario, liquidaciones.get(1)));
        mvc.perform(get("/api/v1/cortes/" + escenario.corteId() + "/estado-cuenta")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resumen.propuestas").value(2))
                .andExpect(jsonPath("$.resumen.porConfirmarExactos").value(2))
                .andExpect(jsonPath("$.resumen.montoPorConfirmarExactos").value(monto.toPlainString()));
        List<Long> cruces = propuestos(escenario.corteId());

        mvc.perform(confirmarExactos(escenario.corteId(), REVISADO, "ANALISTA"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.confirmados").value(2))
                .andExpect(jsonPath("$.omitidos").isEmpty())
                .andExpect(jsonPath("$.resumen.propuestas").value(0))
                .andExpect(jsonPath("$.resumen.confirmadas").value(2))
                .andExpect(jsonPath("$.resumen.colisiones").value(1))
                .andExpect(jsonPath("$.resumen.porConfirmarExactos").value(0))
                .andExpect(jsonPath("$.resumen.montoPorConfirmarExactos").value("0.00"));

        for (long cruce : cruces) {
            assertThat(estados(cruce))
                    .containsEntry("cruce", "CONFIRMADO")
                    .containsEntry("liquidacion", "CONCILIADA_BANCO")
                    .containsEntry("movimiento", "CONCILIADA");
            assertThat(jdbc.queryForObject(
                            "SELECT q.fecha_pago_real FROM cruce_bancario_liquidaciones l"
                                    + " JOIN liquidaciones q ON q.id = l.liquidacion_id WHERE l.cruce_bancario_id = ?",
                            LocalDate.class,
                            cruce))
                    .as("la fecha de pago real es la de la acreditación (DIN-13)")
                    .isEqualTo(escenario.fechaCorte().plusDays(2));
        }
        List<Map<String, Object>> porCruce = jdbc.queryForList(
                "SELECT registro_id, contexto->>'en_bloque' AS en_bloque, contexto->>'lote' AS lote FROM auditoria"
                        + " WHERE accion = 'CRUCE_BANCARIO_CONFIRMADO' AND registro_id IN (?, ?) ORDER BY registro_id",
                cruces.get(0),
                cruces.get(1));
        assertThat(porCruce)
                .extracting(fila -> ((Number) fila.get("registro_id")).longValue())
                .containsExactlyElementsOf(cruces);
        assertThat(porCruce).extracting(fila -> fila.get("en_bloque")).containsOnly("true");
        String lote = (String) porCruce.getFirst().get("lote");
        assertThat(porCruce).extracting(fila -> fila.get("lote")).containsOnly(lote);
        assertThat(jdbc.queryForMap(
                        "SELECT tabla, registro_id, contexto->>'lote' AS lote, contexto->>'confirmados' AS confirmados,"
                                + " contexto->>'monto' AS monto, contexto->>'revisado' AS revisado FROM auditoria"
                                + " WHERE accion = ? AND registro_id = ?",
                        EN_BLOQUE,
                        escenario.corteId()))
                .containsEntry("tabla", "cortes")
                .containsEntry("registro_id", escenario.corteId())
                .containsEntry("lote", lote)
                .containsEntry("confirmados", "2")
                .containsEntry("monto", monto.toPlainString())
                .containsEntry("revisado", "true");
        assertThat(linea(vista(escenario.corteId()), liquidaciones.get(2))).containsEntry("resultado", "COLISION");
    }

    @Test
    @DisplayName("CP-041-05-2 La de otro monto, aunque sea un centavo, no entra en el bloque: sigue propuesta y pide su"
            + " decisión con justificación (AP-277)")
    void otroMontoNoEntra() throws Exception {
        Escenario escenario = cruzado(false);
        List<String> liquidaciones = liquidaciones(escenario);
        mvc.perform(get("/api/v1/cortes/" + escenario.corteId() + "/estado-cuenta")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(jsonPath("$.resumen.propuestas").value(2))
                .andExpect(jsonPath("$.resumen.porConfirmarExactos").value(1))
                .andExpect(jsonPath("$.resumen.montoPorConfirmarExactos")
                        .value(esperado(escenario, liquidaciones.getFirst()).toPlainString()));

        mvc.perform(confirmarExactos(escenario.corteId(), REVISADO, "CONTADORA"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.confirmados").value(1))
                .andExpect(jsonPath("$.omitidos").isEmpty())
                .andExpect(jsonPath("$.resumen.propuestas").value(1))
                .andExpect(jsonPath("$.resumen.porConfirmarExactos").value(0));

        String vista = vista(escenario.corteId());
        assertThat(linea(vista, liquidaciones.get(0))).containsEntry("resultado", "CONFIRMADA");
        assertThat(linea(vista, liquidaciones.get(1)))
                .containsEntry("resultado", "PROPUESTA")
                .containsEntry("diferencia", "0.01");
        assertThat(linea(vista, liquidaciones.get(2))).containsEntry("resultado", "COLISION");
    }

    @Test
    @DisplayName("CP-041-05-3 Con elegidas, solo se confirman las que cumplen; las demás vuelven en omitidos con su"
            + " motivo, y sin ninguna que confirmar no queda evento del acto")
    void elegidas() throws Exception {
        Escenario escenario = cruzado(false);
        long exacto = propuesto(escenario.corteId(), "0.00");
        long conDiferencia = propuesto(escenario.corteId(), "0.01");

        String respuesta = mvc.perform(confirmarExactos(
                        escenario.corteId(),
                        "{\"revisado\":true,\"cruceIds\":[" + exacto + "," + conDiferencia + ",999999999," + exacto
                                + "]}",
                        "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.confirmados").value(1))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(JsonPath.<List<Number>>read(respuesta, "$.omitidos[*].cruceId"))
                .extracting(Number::longValue)
                .containsExactly(conDiferencia, 999_999_999L);
        assertThat(JsonPath.<String>read(respuesta, "$.omitidos[0].motivo")).contains("otro monto");
        assertThat(JsonPath.<String>read(respuesta, "$.omitidos[1].motivo")).contains("no es de este corte");
        assertThat(estados(exacto)).containsEntry("cruce", "CONFIRMADO");
        assertThat(estados(conDiferencia)).containsEntry("cruce", "PROPUESTO");

        mvc.perform(confirmarExactos(escenario.corteId(), "{\"revisado\":true,\"cruceIds\":[" + exacto + "]}", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.confirmados").value(0))
                .andExpect(jsonPath("$.omitidos[0].cruceId").value(exacto))
                .andExpect(jsonPath("$.omitidos[0].motivo").value(containsString("CONFIRMADA")));
        assertThat(eventosDelBloque(escenario.corteId())).isEqualTo(1);
        assertThat(confirmaciones(List.of(exacto, conDiferencia))).isEqualTo(1);
    }

    @Test
    @DisplayName("CP-041-05-4 Sin la declaración no se confirma nada (422); la petición mal formada es 400, el auditor"
            + " no puede (403) y el corte que no existe es 404")
    void validacionesYPermisos() throws Exception {
        Escenario escenario = cruzado(true);
        long corte = escenario.corteId();

        mvc.perform(confirmarExactos(corte, "{}", "ANALISTA")).andExpect(status().isBadRequest());
        mvc.perform(confirmarExactos(corte, "{\"revisado\":false}", "ANALISTA"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.codigo").value("DECLARACION_OBLIGATORIA"));
        mvc.perform(confirmarExactos(corte, "{\"revisado\":true,\"cruceIds\":[]}", "ANALISTA"))
                .andExpect(status().isBadRequest());
        mvc.perform(confirmarExactos(corte, "{\"revisado\":true,\"otro\":1}", "ANALISTA"))
                .andExpect(status().isBadRequest());
        mvc.perform(confirmarExactos(corte, REVISADO, "AUDITOR")).andExpect(status().isForbidden());
        mvc.perform(confirmarExactos(999_999_999L, REVISADO, "ANALISTA")).andExpect(status().isNotFound());

        assertThat(propuestos(corte)).hasSize(2);
        assertThat(confirmaciones(propuestos(corte))).isZero();
        assertThat(eventosDelBloque(corte)).isZero();
    }

    @Test
    @DisplayName(
            "CP-041-05-5 Todo o nada: si otra persona trata un cruce mientras se confirma el bloque, no se confirma"
                    + " ninguno y se responde 409 con el motivo")
    void todoONada() throws Exception {
        Escenario escenario = cruzado(true);
        List<Long> cruces = propuestos(escenario.corteId());
        assertThat(cruces).hasSize(2);
        long primero = cruces.getFirst();
        long segundo = cruces.getLast();
        long usuario = jdbc.queryForObject("SELECT min(id) FROM usuarios", Long.class);

        MockHttpServletResponse respuesta;
        try (Connection otraPersona = baseDeDatos.getConnection()) {
            otraPersona.setAutoCommit(false);
            try (PreparedStatement bloqueo =
                    otraPersona.prepareStatement("SELECT id FROM cruces_bancarios WHERE id = ? FOR UPDATE")) {
                bloqueo.setLong(1, segundo);
                bloqueo.executeQuery().close();
            }
            CompletableFuture<MockHttpServletResponse> enBloque = CompletableFuture.supplyAsync(() -> {
                try {
                    return mvc.perform(confirmarExactos(escenario.corteId(), REVISADO, "ANALISTA"))
                            .andReturn()
                            .getResponse();
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
            esperarAQueEspere();
            try (PreparedStatement confirma = otraPersona.prepareStatement("UPDATE cruces_bancarios SET estado ="
                    + " 'CONFIRMADO', confirmado_por = ?, confirmado_at = now() WHERE id = ?")) {
                confirma.setLong(1, usuario);
                confirma.setLong(2, segundo);
                assertThat(confirma.executeUpdate()).isEqualTo(1);
            }
            otraPersona.commit();
            respuesta = enBloque.get(30, TimeUnit.SECONDS);
        }

        assertThat(respuesta.getStatus()).isEqualTo(409);
        assertThat(JsonPath.<String>read(respuesta.getContentAsString(), "$.codigo"))
                .isEqualTo("TRANSICION_INVALIDA");
        assertThat(JsonPath.<String>read(respuesta.getContentAsString(), "$.quePaso"))
                .contains(Long.toString(segundo));
        assertThat(estados(primero))
                .as("el primero se había confirmado en la misma transacción: se deshace")
                .containsEntry("cruce", "PROPUESTO")
                .containsEntry("movimiento", "PENDIENTE");
        assertThat(estados(primero).get("liquidacion")).isNotEqualTo("CONCILIADA_BANCO");
        assertThat(confirmaciones(List.of(primero))).isZero();
        assertThat(eventosDelBloque(escenario.corteId())).isZero();
    }

    private int confirmaciones(List<Long> cruces) {
        return cruces.stream()
                .mapToInt(cruce -> jdbc.queryForObject(
                        "SELECT count(*) FROM auditoria WHERE accion = 'CRUCE_BANCARIO_CONFIRMADO' AND registro_id = ?",
                        Integer.class,
                        cruce))
                .sum();
    }

    private int eventosDelBloque(long corteId) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM auditoria WHERE accion = ? AND tabla = 'cortes' AND registro_id = ?",
                Integer.class,
                EN_BLOQUE,
                corteId);
    }

    /** Espera a que la confirmación en bloque quede esperando el cruce que tiene la otra persona. */
    private void esperarAQueEspere() throws InterruptedException {
        Instant limite = Instant.now().plus(Duration.ofSeconds(20));
        while (jdbc.queryForObject(
                        "SELECT count(*) FROM pg_locks l JOIN pg_stat_activity a ON a.pid = l.pid WHERE NOT l.granted"
                                + " AND a.query LIKE 'UPDATE cruces_bancarios%'",
                        Integer.class)
                == 0) {
            assertThat(Instant.now())
                    .as("la confirmación en bloque no llegó al cruce bloqueado")
                    .isBefore(limite);
            Thread.sleep(50);
        }
    }

    /** El corte preparado, con su estado de cuenta cargado y cruzado. */
    private Escenario cruzado(boolean sinDiferencia) throws Exception {
        EscenarioDeConciliacion escenarios = new EscenarioDeConciliacion(ingesta, corridas, usuariosConsulta, jdbc);
        Escenario escenario = escenarios.preparar(salida);
        escenarios.prepararElCorte(escenario);
        if (sinDiferencia) {
            escenarios.cargarEstadoDeCuentaSinDiferencia(escenario);
        } else {
            escenarios.cargarEstadoDeCuenta(escenario);
        }
        mvc.perform(post("/api/v1/cortes/" + escenario.corteId() + "/estado-cuenta/cruzar")
                        .with(UsuariosDePrueba.sesion(usuarios, "ANALISTA"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk());
        return escenario;
    }

    private RequestBuilder confirmarExactos(long corteId, String cuerpo, String rol) {
        return post("/api/v1/cortes/" + corteId + "/estado-cuenta/confirmar-exactos")
                .with(UsuariosDePrueba.sesion(usuarios, rol))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(cuerpo);
    }

    /** Las liquidaciones del escenario en el orden del estado de cuenta sintético. */
    private static List<String> liquidaciones(Escenario escenario) {
        return List.copyOf(
                GeneradorDeSinteticos.valorDepositadoPorLiquidacion(escenario.fechaCorte(), escenario.semilla())
                        .keySet());
    }

    private static BigDecimal esperado(Escenario escenario, String liquidacion) {
        return GeneradorDeSinteticos.valorDepositadoPorLiquidacion(escenario.fechaCorte(), escenario.semilla())
                .get(liquidacion)
                .setScale(2, RoundingMode.UNNECESSARY);
    }

    private List<Long> propuestos(long corteId) {
        return jdbc.queryForList(
                "SELECT DISTINCT c.id FROM cruces_bancarios c JOIN cruce_bancario_liquidaciones l"
                        + " ON l.cruce_bancario_id = c.id JOIN liquidaciones q ON q.id = l.liquidacion_id"
                        + " WHERE q.corte_id = ? AND c.estado = 'PROPUESTO' ORDER BY c.id",
                Long.class,
                corteId);
    }

    private long propuesto(long corteId, String diferencia) throws Exception {
        List<Number> ids = JsonPath.read(
                vista(corteId),
                "$.liquidaciones[?(@.resultado == 'PROPUESTA' && @.diferencia == '" + diferencia
                        + "')].cruceBancarioId");
        assertThat(ids).hasSize(1);
        return ids.getFirst().longValue();
    }

    private Map<String, Object> estados(long cruce) {
        return jdbc.queryForMap(
                "SELECT c.estado AS cruce, q.estado AS liquidacion, p.estado_conciliacion AS movimiento"
                        + " FROM cruces_bancarios c"
                        + " JOIN cruce_bancario_liquidaciones l ON l.cruce_bancario_id = c.id"
                        + " JOIN liquidaciones q ON q.id = l.liquidacion_id"
                        + " JOIN cruce_bancario_partidas d ON d.cruce_bancario_id = c.id"
                        + " JOIN partidas_estado_cuenta p ON p.id = d.partida_estado_cuenta_id WHERE c.id = ?",
                cruce);
    }

    private String vista(long corteId) throws Exception {
        return mvc.perform(get("/api/v1/cortes/" + corteId + "/estado-cuenta")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
    }

    private static Map<String, Object> linea(String vista, String numeroLiquidacion) {
        List<Map<String, Object>> lineas =
                JsonPath.read(vista, "$.liquidaciones[?(@.numeroLiquidacion == '" + numeroLiquidacion + "')]");
        assertThat(lineas).hasSize(1);
        return lineas.getFirst();
    }
}
