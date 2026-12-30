package com.veris.conciliacion.api.integracion.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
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
import com.veris.conciliacion.batch.aplicacion.cruce.CruceNoValido;
import com.veris.conciliacion.batch.aplicacion.cruce.CrucePropuestoService;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaService;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioService;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Los cruces propuestos de un corte de punta a punta (SCR-009; HU-020; OPA-030 a OPA-034; AP-264) sobre PostgreSQL 18.7
 * real. El reporte trae la cuenta por cobrar de un vale con otra fecha: el motor la propone (AP-402). Datos sintéticos, pendientes de validar con real.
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
@DisplayName("Cruces propuestos (SCR-009; HU-020)")
class CrucesPropuestosTest {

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
    private CrucePropuestoService cruces;

    @Autowired
    private JdbcTemplate jdbc;

    @TempDir
    private Path salida;

    @Test
    @DisplayName(
            "CP-020-02-2 El corte muestra su cruce propuesto, con el vale, su cuenta por cobrar y lo que no coincide;"
                    + " quien solo consulta también lo ve")
    void lista() throws Exception {
        Escenario escenario = conOtraFecha();

        mvc.perform(get(propuestos(escenario)).with(UsuariosDePrueba.sesion(usuarios, AUDITOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].estado").value("PROPUESTO"))
                .andExpect(jsonPath("$.content[0].regla").value("vale-cxc"))
                .andExpect(jsonPath("$.content[0].noCoinciden.length()").value(1))
                .andExpect(jsonPath("$.content[0].noCoinciden[0]").value("fecha"))
                .andExpect(jsonPath("$.content[0].candidatasAlternas").value(0))
                .andExpect(jsonPath("$.content[0].porImporte").value(false))
                .andExpect(jsonPath("$.content[0].otrasDelLoteYVoucher").isArray())
                .andExpect(jsonPath("$.content[0].vale.liquidacion").isString())
                .andExpect(jsonPath("$.content[0].vale.valor").isString())
                .andExpect(jsonPath("$.content[0].cuentaPorCobrar.asiento").isString())
                .andExpect(jsonPath("$.content[0].observacion").isEmpty());
        mvc.perform(get(propuestos(escenario))
                        .param("estado", "CONFIRMADO")
                        .with(UsuariosDePrueba.sesion(usuarios, AUDITOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get(propuestos(escenario)).param("estado", "OTRO").with(UsuariosDePrueba.sesion(usuarios, AUDITOR)))
                .andExpect(status().isBadRequest());
        mvc.perform(get(propuestos(escenario)).param("size", "501").with(UsuariosDePrueba.sesion(usuarios, AUDITOR)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("PAGINA_DEMASIADO_GRANDE"));
        mvc.perform(get("/api/v1/cortes/999999999/matches-debiles").with(UsuariosDePrueba.sesion(usuarios, AUDITOR)))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("CP-020-02-3 Al confirmar quedan quién y cuándo y el vale pasa a conciliado; confirmarlo otra vez no"
            + " tiene efecto y avisa (CP-020-04-1); quien solo consulta no puede")
    void confirmar() throws Exception {
        Escenario escenario = conOtraFecha();
        long match = propuesto(escenario);
        long vale = jdbc.queryForObject("SELECT transaccion_id FROM matches WHERE id = ?", Long.class, match);

        mvc.perform(confirmar(match, "{}").with(UsuariosDePrueba.sesion(usuarios, AUDITOR)))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/matches/" + match + "/confirmar")
                        .with(UsuariosDePrueba.sesion(usuarios, ANALISTA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
        mvc.perform(confirmar(match, "{}").with(UsuariosDePrueba.sesion(usuarios, ANALISTA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("CONFIRMADO"))
                .andExpect(jsonPath("$.confirmadoPor").value("Prueba " + ANALISTA))
                .andExpect(jsonPath("$.confirmadoAt").isString());

        assertThat(jdbc.queryForMap(
                        "SELECT tipo, estado, confirmado_por IS NOT NULL AS con_persona, confirmado_at IS NOT NULL"
                                + " AS con_fecha FROM matches WHERE id = ?",
                        match))
                .containsEntry("tipo", "DEBIL")
                .containsEntry("estado", "CONFIRMADO")
                .containsEntry("con_persona", true)
                .containsEntry("con_fecha", true);
        assertThat(estadoDelVale(vale)).isEqualTo("CONCILIADA");
        assertThat(contar(
                        "SELECT count(*) FROM auditoria WHERE accion = 'MATCH_CONFIRMADO' AND tabla = 'matches'"
                                + " AND registro_id = ?",
                        match))
                .isOne();
        mvc.perform(confirmar(match, "{}").with(UsuariosDePrueba.sesion(usuarios, ANALISTA)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("TRANSICION_INVALIDA"));
        mvc.perform(get(propuestos(escenario))
                        .param("estado", "CONFIRMADO")
                        .with(UsuariosDePrueba.sesion(usuarios, AUDITOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].matchId").value(match));
        mvc.perform(confirmar(999_999_999L, "{}").with(UsuariosDePrueba.sesion(usuarios, ANALISTA)))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName(
            "CP-020-04-2 Dos personas confirman a la vez la misma propuesta: una sola tiene efecto y la otra recibe"
                    + " el aviso")
    void dosConfirmacionesALaVez() throws Exception {
        Escenario escenario = conOtraFecha();
        long match = propuesto(escenario);
        long una = usuarios.asegurar("una.pruebas@sintetico.invalid", "Prueba Una", ANALISTA);
        long otra = usuarios.asegurar("otra.pruebas@sintetico.invalid", "Prueba Otra", "CONTADORA");
        CountDownLatch salidaALaVez = new CountDownLatch(1);
        List<Future<Boolean>> intentos = new ArrayList<>();

        try (ExecutorService hilos = Executors.newFixedThreadPool(2)) {
            for (long usuario : List.of(una, otra)) {
                intentos.add(hilos.submit(() -> {
                    salidaALaVez.await();
                    try {
                        cruces.confirmar(match, Optional.empty(), usuario);
                        return true;
                    } catch (CruceNoValido aviso) {
                        return false;
                    }
                }));
            }
            salidaALaVez.countDown();
            List<Boolean> resultados = new ArrayList<>();
            for (Future<Boolean> intento : intentos) {
                resultados.add(intento.get(30, TimeUnit.SECONDS));
            }
            assertThat(resultados).containsExactlyInAnyOrder(true, false);
        }
        assertThat(contar(
                        "SELECT count(*) FROM auditoria WHERE accion = 'MATCH_CONFIRMADO' AND registro_id = ?", match))
                .isOne();
    }

    @Test
    @DisplayName(
            "CP-020-02-4 Al rechazar quedan quién, cuándo y por qué; el vale vuelve a la bandeja con el motivo OTRO y"
                    + " el reproceso no vuelve a proponer ese par")
    void rechazar() throws Exception {
        Escenario escenario = conOtraFecha();
        long match = propuesto(escenario);
        long vale = jdbc.queryForObject("SELECT transaccion_id FROM matches WHERE id = ?", Long.class, match);

        mvc.perform(rechazar(match, "{}").with(UsuariosDePrueba.sesion(usuarios, ANALISTA)))
                .andExpect(status().isBadRequest());
        mvc.perform(rechazar(match, "{\"motivo\":\"No es la venta de este vale\"}")
                        .with(UsuariosDePrueba.sesion(usuarios, ANALISTA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("RECHAZADO"));

        assertThat(jdbc.queryForMap(
                        "SELECT estado, rechazado_por IS NOT NULL AS con_persona FROM matches WHERE id = ?", match))
                .containsEntry("estado", "RECHAZADO")
                .containsEntry("con_persona", true);
        assertThat(estadoDelVale(vale)).isEqualTo("NO_CUADRADA");
        assertThat(jdbc.queryForMap(
                        "SELECT origen, motivo, estado, detalle, jsonb_array_length(candidatos) AS candidatas"
                                + " FROM errores_conciliacion WHERE transaccion_id = ?",
                        vale))
                .containsEntry("origen", "PERSONA")
                .containsEntry("motivo", "OTRO")
                .containsEntry("estado", "ABIERTO")
                .containsEntry("candidatas", 1)
                .containsEntry("detalle", "Una persona rechazó el cruce propuesto: No es la venta de este vale");
        assertThat(contar(
                        "SELECT count(*) FROM auditoria WHERE accion = 'MATCH_RECHAZADO' AND registro_id = ?"
                                + " AND contexto->>'motivo' = 'No es la venta de este vale'",
                        match))
                .isOne();
        mvc.perform(rechazar(match, "{\"motivo\":\"otra vez\"}").with(UsuariosDePrueba.sesion(usuarios, ANALISTA)))
                .andExpect(status().isConflict());

        String lanzado = mvc.perform(post("/api/v1/cortes/" + escenario.corteId() + "/reproceso")
                        .with(UsuariosDePrueba.sesion(usuarios, ANALISTA))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isAccepted())
                .andReturn()
                .getResponse()
                .getContentAsString();
        escenarios().esperar(((Number) JsonPath.read(lanzado, "$.corridaId")).longValue());
        assertThat(contar(
                        "SELECT count(*) FROM matches WHERE transaccion_id = ? AND estado IN ('PROPUESTO','CONFIRMADO')",
                        vale))
                .as("el par rechazado no se vuelve a proponer")
                .isZero();
        assertThat(estadoDelVale(vale)).isEqualTo("NO_CUADRADA");
    }

    @Test
    @DisplayName("CP-020-03-1 Con otra candidata, el vale queda cruzado a mano con la elegida y la propuesta rechazada;"
            + " una propuesta con candidatas alternas no se confirma en bloque")
    void elegirOtraCandidata() throws Exception {
        EscenarioDeConciliacion escenarios = escenarios();
        Escenario escenario = escenarios.preparar(salida);
        escenarios.cargarReporteConNovedadesDeCajaYOtraCandidata(escenario);
        escenarios.conciliar(escenario);
        long match = propuesto(escenario);
        long vale = jdbc.queryForObject("SELECT transaccion_id FROM matches WHERE id = ?", Long.class, match);

        mvc.perform(get(propuestos(escenario)).with(UsuariosDePrueba.sesion(usuarios, AUDITOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].candidatasAlternas").value(1));
        String candidatas = mvc.perform(get("/api/v1/matches/" + match + "/candidatas")
                        .with(UsuariosDePrueba.sesion(usuarios, AUDITOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.candidatas.length()").value(2))
                .andReturn()
                .getResponse()
                .getContentAsString();
        List<Map<String, Object>> alternas = JsonPath.read(candidatas, "$.candidatas[?(@.propuesta == false)]");
        assertThat(alternas)
                .singleElement()
                .satisfies(alterna ->
                        assertThat(alterna.get("noCoinciden")).asList().containsExactly("autorizacion", "fecha"));
        List<Number> idsDeLasAlternas =
                JsonPath.read(candidatas, "$.candidatas[?(@.propuesta == false)].cuentaPorCobrar.partidaId");
        long elegida = idsDeLasAlternas.getFirst().longValue();

        mvc.perform(post("/api/v1/matches/confirmar-lote")
                        .with(UsuariosDePrueba.sesion(usuarios, ANALISTA))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"matchIds\":[" + match + "]}"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.codigo").value("LOTE_CON_CANDIDATOS_ALTERNOS"));
        assertThat(estadoDelVale(vale)).isEqualTo("PROPUESTA_DEBIL");
        mvc.perform(confirmar(match, "{\"partidaElegidaId\":999999999}")
                        .with(UsuariosDePrueba.sesion(usuarios, ANALISTA)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.quePaso").value(containsString("no es una candidata")));
        mvc.perform(confirmar(match, "{\"partidaElegidaId\":" + elegida + "}")
                        .with(UsuariosDePrueba.sesion(usuarios, ANALISTA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("CONFIRMADO"));

        assertThat(jdbc.queryForObject("SELECT estado FROM matches WHERE id = ?", String.class, match))
                .isEqualTo("RECHAZADO");
        assertThat(jdbc.queryForMap(
                        "SELECT tipo, regla_aplicada, partida_erp_id, corrida_id IS NULL AS sin_corrida,"
                                + " confirmado_por IS NOT NULL AS con_persona FROM matches"
                                + " WHERE transaccion_id = ? AND estado = 'CONFIRMADO'",
                        vale))
                .containsEntry("tipo", "MANUAL")
                .containsEntry("regla_aplicada", "eleccion-de-candidata")
                .containsEntry("partida_erp_id", elegida)
                .containsEntry("sin_corrida", true)
                .containsEntry("con_persona", true);
        assertThat(estadoDelVale(vale)).isEqualTo("CONCILIADA");
        assertThat(contar("SELECT count(*) FROM errores_conciliacion WHERE transaccion_id = ?", vale))
                .as("el vale quedó cruzado: no va a la bandeja de errores")
                .isZero();
    }

    @Test
    @DisplayName(
            "CP-020-02-5 En bloque, cada propuesta se confirma por su cuenta y la que no existe sale con su motivo")
    void confirmarEnBloque() throws Exception {
        Escenario escenario = conOtraFecha();
        long match = propuesto(escenario);

        mvc.perform(post("/api/v1/matches/confirmar-lote")
                        .with(UsuariosDePrueba.sesion(usuarios, ANALISTA))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"matchIds\":[" + match + ",999999999]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.confirmados.length()").value(1))
                .andExpect(jsonPath("$.confirmados[0].matchId").value(match))
                .andExpect(jsonPath("$.confirmados[0].estado").value("CONFIRMADO"))
                .andExpect(jsonPath("$.rechazados.length()").value(1))
                .andExpect(jsonPath("$.rechazados[0].matchId").value(999_999_999))
                .andExpect(jsonPath("$.rechazados[0].porQue").value(containsString("No existe")));
        mvc.perform(post("/api/v1/matches/confirmar-lote")
                        .with(UsuariosDePrueba.sesion(usuarios, ANALISTA))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"matchIds\":[" + match + "]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.confirmados.length()").value(0))
                .andExpect(jsonPath("$.rechazados[0].porQue").value(containsString("ya no está propuesto")));
        mvc.perform(post("/api/v1/matches/confirmar-lote")
                        .with(UsuariosDePrueba.sesion(usuarios, ANALISTA))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"matchIds\":[]}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName(
            "CP-021-01-10 La propuesta por el importe se ve con todo coincidente y sin otra candidata que elegir; al"
                    + " confirmarla quedan quién y cuándo y el vale pasa a conciliado (AP-266)")
    void propuestaPorImporte() throws Exception {
        Escenario escenario = conOtraDeOtroImporte();
        long match = propuesto(escenario);
        long vale = jdbc.queryForObject("SELECT transaccion_id FROM matches WHERE id = ?", Long.class, match);

        mvc.perform(get(propuestos(escenario)).with(UsuariosDePrueba.sesion(usuarios, AUDITOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].regla").value("vale-cxc"))
                .andExpect(jsonPath("$.content[0].noCoinciden.length()").value(0))
                .andExpect(jsonPath("$.content[0].candidatasAlternas").value(0));
        mvc.perform(get("/api/v1/matches/" + match + "/candidatas").with(UsuariosDePrueba.sesion(usuarios, AUDITOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.candidatas.length()").value(1))
                .andExpect(jsonPath("$.candidatas[0].propuesta").value(true));
        mvc.perform(confirmar(match, "{}").with(UsuariosDePrueba.sesion(usuarios, ANALISTA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("CONFIRMADO"));

        assertThat(jdbc.queryForMap(
                        "SELECT tipo, estado, confirmado_por IS NOT NULL AS con_persona FROM matches WHERE id = ?",
                        match))
                .containsEntry("tipo", "DEBIL")
                .containsEntry("estado", "CONFIRMADO")
                .containsEntry("con_persona", true);
        assertThat(estadoDelVale(vale)).isEqualTo("CONCILIADA");
    }

    @Test
    @DisplayName(
            "CP-021-01-15 La propuesta por el importe dice que lo es y trae la otra cuenta por cobrar de su lote y su"
                    + " voucher, con lo que no coincide con el vale (AP-312)")
    void propuestaPorImporteConLaOtra() throws Exception {
        Escenario escenario = conOtraDeOtroImporte();
        long match = propuesto(escenario);
        long propuesta = jdbc.queryForObject("SELECT partida_erp_id FROM matches WHERE id = ?", Long.class, match);

        mvc.perform(get(propuestos(escenario)).with(UsuariosDePrueba.sesion(usuarios, AUDITOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].porImporte").value(true))
                .andExpect(jsonPath("$.content[0].cuentaPorCobrar.partidaId").value(propuesta))
                .andExpect(
                        jsonPath("$.content[0].otrasDelLoteYVoucher.length()").value(1))
                .andExpect(jsonPath("$.content[0].otrasDelLoteYVoucher[0].partidaId")
                        .value(not(propuesta), Long.class))
                .andExpect(
                        jsonPath("$.content[0].otrasDelLoteYVoucher[0].asiento").isString())
                .andExpect(
                        jsonPath("$.content[0].otrasDelLoteYVoucher[0].valor").isString())
                .andExpect(jsonPath("$.content[0].otrasDelLoteYVoucher[0].noCoinciden.length()")
                        .value(1))
                .andExpect(jsonPath("$.content[0].otrasDelLoteYVoucher[0].noCoinciden[0]")
                        .value("valor"))
                .andExpect(jsonPath("$.content[0].otrasDelLoteYVoucher[0].cruzadaConOtroVale")
                        .value(false));
    }

    @Test
    @DisplayName(
            "CP-021-01-11 Si una persona rechaza la propuesta por el importe, el reproceso deja el vale con la cuenta"
                    + " por cobrar de otro importe: diferencia de valor, en la bandeja (AP-266)")
    void propuestaPorImporteRechazada() throws Exception {
        Escenario escenario = conOtraDeOtroImporte();
        long match = propuesto(escenario);
        long vale = jdbc.queryForObject("SELECT transaccion_id FROM matches WHERE id = ?", Long.class, match);

        mvc.perform(rechazar(match, "{\"motivo\":\"No es la venta de este vale\"}")
                        .with(UsuariosDePrueba.sesion(usuarios, ANALISTA)))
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
        escenarios().esperar(((Number) JsonPath.read(lanzado, "$.corridaId")).longValue());

        assertThat(contar(
                        "SELECT count(*) FROM matches WHERE transaccion_id = ? AND estado IN ('PROPUESTO','CONFIRMADO')",
                        vale))
                .isZero();
        assertThat(estadoDelVale(vale)).isEqualTo("NO_CUADRADA");
        assertThat(jdbc.queryForObject(
                        "SELECT motivo FROM errores_conciliacion WHERE transaccion_id = ?"
                                + " AND estado IN ('ABIERTO','EN_INVESTIGACION','EN_REPROCESO')",
                        String.class,
                        vale))
                .isEqualTo("DIF_VALOR_CENTAVOS");
    }

    private EscenarioDeConciliacion escenarios() {
        return new EscenarioDeConciliacion(ingesta, corridas, usuariosConsulta, jdbc);
    }

    /** Una entrega conciliada con el reporte que trae un vale con otra fecha: deja un cruce propuesto (AP-402). */
    private Escenario conOtraFecha() throws Exception {
        EscenarioDeConciliacion escenarios = escenarios();
        Escenario escenario = escenarios.preparar(salida);
        escenarios.cargarReporteConOtraFecha(escenario, 1);
        escenarios.conciliar(escenario);
        return escenario;
    }

    @Test
    @DisplayName("CP-020-01-4 Lo que el motor concilió con otra autorización se ve aparte, con el motivo y las dos"
            + " autorizaciones; ni espera a una persona ni se confunde con lo que alguien confirmó (AP-542)")
    void conciliadosConObservacion() throws Exception {
        EscenarioDeConciliacion escenarios = escenarios();
        Escenario escenario = escenarios.preparar(salida);
        escenarios.cargarReporteConNovedadesDeCaja(escenario);
        escenarios.conciliar(escenario);
        Map<String, Object> cruce = jdbc.queryForMap(
                "SELECT m.id, t.id AS vale, t.autorizacion AS del_vale,"
                        + " coalesce(p.valores_originales->>'autorizacion', p.autorizacion) AS del_erp"
                        + " FROM matches m JOIN transacciones_canonicas t ON t.id = m.transaccion_id"
                        + " JOIN partidas_abiertas_erp p ON p.id = m.partida_erp_id"
                        + " WHERE t.corte_id = ? AND m.regla_aplicada = 'vale-cxc-por-fecha'",
                escenario.corteId());

        mvc.perform(get(propuestos(escenario))
                        .param("estado", "OBSERVADO")
                        .with(UsuariosDePrueba.sesion(usuarios, AUDITOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].matchId").value(cruce.get("id")))
                .andExpect(jsonPath("$.content[0].estado").value("CONFIRMADO"))
                .andExpect(jsonPath("$.content[0].noCoinciden.length()").value(1))
                .andExpect(jsonPath("$.content[0].noCoinciden[0]").value("autorizacion"))
                .andExpect(jsonPath("$.content[0].observacion")
                        .value("La autorización no coincide (" + cruce.get("del_vale") + " en el vale, "
                                + cruce.get("del_erp") + " en el ERP). Lote, voucher, valor y fecha sí coinciden."));
        assertThat(estadoDelVale(((Number) cruce.get("vale")).longValue())).isEqualTo("CONCILIADA");
        for (String otro : List.of("PROPUESTO", "CONFIRMADO", "RECHAZADO")) {
            mvc.perform(get(propuestos(escenario))
                            .param("estado", otro)
                            .with(UsuariosDePrueba.sesion(usuarios, AUDITOR)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(0));
        }
        mvc.perform(rechazar(((Number) cruce.get("id")).longValue(), "{\"motivo\":\"No es\"}")
                        .with(UsuariosDePrueba.sesion(usuarios, ANALISTA)))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("CP-020-02-13 Con otra fecha en AX, el vale no se concilia solo: se propone por la regla exacta, dice"
            + " que no coincide la fecha y no que sea por el importe; al confirmarlo queda conciliado (AP-402)")
    void propuestaPorLaFecha() throws Exception {
        EscenarioDeConciliacion escenarios = escenarios();
        Escenario escenario = escenarios.preparar(salida);
        escenarios.cargarReporteConOtraFecha(escenario, 1);
        escenarios.conciliar(escenario);
        long match = propuesto(escenario);
        long vale = jdbc.queryForObject("SELECT transaccion_id FROM matches WHERE id = ?", Long.class, match);

        assertThat(estadoDelVale(vale)).isEqualTo("PROPUESTA_DEBIL");
        mvc.perform(get(propuestos(escenario)).with(UsuariosDePrueba.sesion(usuarios, AUDITOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].regla").value("vale-cxc"))
                .andExpect(jsonPath("$.content[0].noCoinciden.length()").value(1))
                .andExpect(jsonPath("$.content[0].noCoinciden[0]").value("fecha"))
                .andExpect(jsonPath("$.content[0].candidatasAlternas").value(0))
                .andExpect(jsonPath("$.content[0].porImporte").value(false));
        mvc.perform(confirmar(match, "{}").with(UsuariosDePrueba.sesion(usuarios, ANALISTA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("CONFIRMADO"));

        assertThat(estadoDelVale(vale)).isEqualTo("CONCILIADA");
        assertThat(jdbc.queryForMap(
                        "SELECT tipo, regla_aplicada, confirmado_por IS NOT NULL AS con_persona FROM matches"
                                + " WHERE id = ?",
                        match))
                .containsEntry("tipo", "DEBIL")
                .containsEntry("regla_aplicada", "vale-cxc")
                .containsEntry("con_persona", true);
    }

    /** Una entrega conciliada con el reporte que trae otra cuenta por cobrar de otro importe para un vale (AP-266). */
    private Escenario conOtraDeOtroImporte() throws Exception {
        EscenarioDeConciliacion escenarios = escenarios();
        Escenario escenario = escenarios.preparar(salida);
        escenarios.cargarReporteConOtraDeOtroImporte(escenario);
        escenarios.conciliar(escenario);
        return escenario;
    }

    private long propuesto(Escenario escenario) {
        return jdbc.queryForObject(
                "SELECT m.id FROM matches m JOIN transacciones_canonicas t ON t.id = m.transaccion_id"
                        + " WHERE t.corte_id = ? AND m.estado = 'PROPUESTO'",
                Long.class,
                escenario.corteId());
    }

    private String estadoDelVale(long vale) {
        return jdbc.queryForObject("SELECT estado FROM transacciones_canonicas WHERE id = ?", String.class, vale);
    }

    private int contar(String sql, Object... parametros) {
        return jdbc.queryForObject(sql, Integer.class, parametros);
    }

    private static String propuestos(Escenario escenario) {
        return "/api/v1/cortes/" + escenario.corteId() + "/matches-debiles";
    }

    private static MockHttpServletRequestBuilder confirmar(long match, String cuerpo) {
        return post("/api/v1/matches/" + match + "/confirmar")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(cuerpo);
    }

    private static MockHttpServletRequestBuilder rechazar(long match, String cuerpo) {
        return post("/api/v1/matches/" + match + "/rechazar")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(cuerpo);
    }
}
