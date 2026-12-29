package com.veris.conciliacion.api.integracion.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.veris.conciliacion.api.integracion.BaseDeDatosDePrueba;
import com.veris.conciliacion.api.integracion.ConfiguracionDePrueba;
import com.veris.conciliacion.api.integracion.ingesta.ArchivosSinteticos;
import com.veris.conciliacion.api.sinteticos.GeneradorDeSinteticos;
import com.veris.conciliacion.batch.aplicacion.catalogos.CatalogoQueryService;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioService;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * El recorrido del panel por la API, de punta a punta y con la entrega sintética de Diners (AP-192): cargar, ver el
 * corte, prepararlo, conciliarlo cuando el banco pagó (AP-293), revisar los errores y generar y descargar el archivo
 * para el ERP. 14 conciliadas, 4 no cuadradas y
 * 1 rechazada; datos sintéticos, pendientes de validar con real.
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
@DisplayName("Recorrido del panel por la API (HU-003, HU-024, HU-026, HU-036, HU-043)")
class FlujoDelPanelTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Duration ESPERA_MAXIMA = Duration.ofSeconds(60);
    private static final String DINERO = "-?[0-9]+\\.[0-9]{2}";

    @DynamicPropertySource
    static void baseDeDatos(DynamicPropertyRegistry registro) {
        BaseDeDatosDePrueba.registrar(registro);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private UsuarioService usuarios;

    @Autowired
    private CatalogoQueryService catalogos;

    @Autowired
    private JdbcTemplate jdbc;

    @TempDir
    private Path salida;

    private RequestPostProcessor analista;
    private long diners;

    @BeforeEach
    void preparar() {
        analista = UsuariosDePrueba.sesion(usuarios, "ANALISTA");
        diners = catalogos.idDeBanco("diners").orElseThrow();
    }

    private JsonNode json(MvcResult resultado) throws Exception {
        return JSON.readTree(resultado.getResponse().getContentAsString());
    }

    private MvcResult cargar(String nombre, String tipo, Long banco, byte[] contenido) throws Exception {
        var peticion = multipart("/api/v1/archivos")
                .file(new MockMultipartFile("archivo", nombre, MediaType.APPLICATION_OCTET_STREAM_VALUE, contenido))
                .param("tipo", tipo)
                .with(analista)
                .with(csrf());
        if (banco != null) {
            peticion.param("bancoId", Long.toString(banco));
        }
        return mvc.perform(peticion).andReturn();
    }

    /** Lanza la corrida de una etapa y mira su estado hasta que termina, como el panel (CA-026-01; AP-293). */
    private JsonNode lanzar(long corteId, String etapa) throws Exception {
        MvcResult lanzada = mvc.perform(post("/api/v1/corridas")
                        .with(analista)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(corrida(corteId, etapa)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.estado").value("EN_EJECUCION"))
                .andReturn();
        long corrida = json(lanzada).path("corridaId").asLong();
        Instant limite = Instant.now().plus(ESPERA_MAXIMA);
        JsonNode detalle;
        do {
            Thread.sleep(Duration.ofMillis(200));
            detalle = json(mvc.perform(get("/api/v1/corridas/" + corrida).with(analista))
                    .andExpect(status().isOk())
                    .andReturn());
        } while ("EN_EJECUCION".equals(detalle.path("estado").stringValue())
                && Instant.now().isBefore(limite));
        return detalle;
    }

    private String corrida(long corteId, String etapa) {
        return "{\"bancoId\": " + diners + ", \"corteId\": " + corteId + ", \"etapa\": \"" + etapa + "\"}";
    }

    @Test
    @DisplayName("CP-003-01-2 y CP-036-02-1 Se carga, se prepara, se concilia, se revisan los errores por motivo y se"
            + " exporta")
    void recorrido() throws Exception {
        LocalDate finDelCorte = ArchivosSinteticos.nuevoCorte();
        GeneradorDeSinteticos.Resultado sinteticos = GeneradorDeSinteticos.generar(
                Path.of(ConfiguracionDePrueba.RUTA_PACKS), salida, finDelCorte, ArchivosSinteticos.nuevaSemilla());
        byte[] entrega = Files.readAllBytes(sinteticos.entrega());

        MvcResult zip = cargar("entrega.zip", "LIQUIDACION", diners, entrega);
        assertThat(zip.getResponse().getStatus()).isEqualTo(201);
        assertThat(json(zip).path("estado").stringValue()).isEqualTo("VALIDADO");
        assertThat(json(zip).path("totalMonto").stringValue()).matches(DINERO);
        MvcResult reporte =
                cargar("reporte-bc.xls", "PARTIDAS_ABIERTAS_ERP", null, Files.readAllBytes(sinteticos.reporteBc()));
        assertThat(reporte.getResponse().getStatus()).isEqualTo(201);
        assertThat(json(reporte).path("estado").stringValue()).isEqualTo("PROCESADO");
        assertThat(json(reporte).path("totalRegistros").asLong())
                .as("20 líneas, menos la del perfil excluido (RB-12)")
                .isEqualTo(19);
        MvcResult repetido = cargar("otra-vez.zip", "LIQUIDACION", diners, entrega);
        assertThat(repetido.getResponse().getStatus()).isEqualTo(200);
        assertThat(json(repetido).path("estado").stringValue()).isEqualTo("DUPLICADO");
        assertThat(json(repetido).path("archivoOriginalId").asLong())
                .isEqualTo(json(zip).path("id").asLong());

        JsonNode cortes = json(mvc.perform(get("/api/v1/cortes")
                        .param("bancoId", Long.toString(diners))
                        .with(analista))
                .andExpect(status().isOk())
                .andReturn());
        JsonNode corte = null;
        for (JsonNode candidato : cortes) {
            if (finDelCorte.toString().equals(candidato.path("fechaHasta").stringValue())) {
                corte = candidato;
            }
        }
        assertThat(corte).as("el corte de la entrega, entre " + cortes).isNotNull();
        assertThat(corte.path("insumosPorConciliar").asInt()).isPositive();
        assertThat(corte.path("ultimaCorridaId").isNull()).isTrue();
        long corteId = corte.path("corteId").asLong();

        // Etapa 1: sin preparar, el corte no se concilia; la preparación deja los vales esperando al banco (AP-293)
        mvc.perform(post("/api/v1/corridas")
                        .with(analista)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(corrida(corteId, "CONCILIAR")))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.codigo").value("CORTE_SIN_PREPARAR"));
        JsonNode preparacion = lanzar(corteId, "PREPARAR");
        assertThat(preparacion.path("tipo").stringValue()).isEqualTo("PREPARACION");
        assertThat(preparacion.path("estado").stringValue()).isEqualTo("COMPLETADA");
        assertThat(preparacion.path("resultados").path("esperandoBanco").asLong())
                .isEqualTo(18);
        mvc.perform(get("/api/v1/cortes/" + corteId).with(analista))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.etapas.preparada").value(true))
                .andExpect(jsonPath("$.etapas.conciliada").value(false))
                .andExpect(jsonPath("$.etapas.valesEsperandoBanco").value(18))
                .andExpect(jsonPath("$.checklistCierre.valesEsperandoBanco").value(18));
        // Etapa 2: el banco pagó todo (el cruce con el estado de cuenta lo recorre EstadoDeCuentaTest)
        jdbc.update(
                "UPDATE liquidaciones SET estado = 'CONCILIADA_BANCO',"
                        + " fecha_pago_real = coalesce(fecha_pago_real, fecha_pago_teorica, fecha_corte)"
                        + " WHERE corte_id = ? AND estado = 'ABIERTA'",
                corteId);
        mvc.perform(get("/api/v1/cortes/" + corteId).with(analista))
                .andExpect(jsonPath("$.etapas.bancoListo").value(true))
                .andExpect(jsonPath("$.etapas.liquidacionesPorDecidir").value(0));

        // Etapa 3: la conciliación con las cuentas por cobrar
        JsonNode corrida = lanzar(corteId, "CONCILIAR");
        assertThat(corrida.path("estado").stringValue()).isEqualTo("COMPLETADA");
        JsonNode resultados = corrida.path("resultados");
        assertThat(resultados.path("conciliadas").asLong()).isEqualTo(14);
        assertThat(resultados.path("erroresAbiertos").asLong()).isEqualTo(4);
        assertThat(resultados.path("rechazadas").asLong()).isEqualTo(1);
        assertThat(resultados.path("totalRegistros").asLong()).isEqualTo(19);
        assertThat(resultados.path("ecuacionOk").asBoolean()).isTrue();
        assertThat(resultados.path("esperandoBanco").asLong()).isZero();
        assertThat(resultados.path("diferencia").path("conteo").asLong()).isZero();
        assertThat(resultados.path("diferencia").path("monto").stringValue()).isEqualTo("0.00");
        assertThat(corrida.path("insumos")).isNotEmpty();
        assertThat(corrida.path("desglose").path("comision").stringValue()).matches(DINERO);

        mvc.perform(get("/api/v1/cortes/" + corteId + "/errores/resumen").with(analista))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pendientes").value(5))
                .andExpect(jsonPath("$.porMotivo[?(@.motivo == 'SIN_REGISTRO')].cantidad")
                        .value(2))
                .andExpect(jsonPath("$.porMotivo[?(@.motivo == 'COLISION')].cantidad")
                        .value(1))
                .andExpect(jsonPath("$.porMotivo[?(@.motivo == 'COLISION')].etiqueta")
                        .value("Más de una cuenta por cobrar posible"))
                .andExpect(jsonPath("$.porMotivo[?(@.motivo == 'DIF_VALOR_CENTAVOS')].etiqueta")
                        .value("Diferencia de valor"))
                .andExpect(jsonPath("$.porMotivo[?(@.motivo == 'DIF_VALOR_CENTAVOS')].cantidad")
                        .value(1))
                .andExpect(jsonPath("$.porMotivo[?(@.motivo == 'RECHAZO_BANCO')].cantidad")
                        .value(1));
        mvc.perform(get("/api/v1/cortes/" + corteId + "/errores")
                        .param("motivo", "SIN_REGISTRO")
                        .with(analista))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].diagnostico.porQue").isNotEmpty())
                .andExpect(
                        jsonPath("$.content[0].diagnostico.quePaso")
                                .value(
                                        "No hay en el reporte del ERP ninguna cuenta por cobrar sin cruzar con el mismo lote, número de vale"
                                                + " y autorización que este vale, ni con el mismo lote, número de vale, valor y fecha."))
                .andExpect(jsonPath("$.content[0].diagnostico.queHacer").value(startsWith("Pida a caja")));
        mvc.perform(get("/api/v1/cortes/" + corteId + "/errores")
                        .param("motivo", "COLISION")
                        .with(analista))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].diagnostico.porQue").value("Más de una cuenta por cobrar posible"))
                .andExpect(jsonPath("$.content[0].diagnostico.quePaso")
                        .value(
                                "Hay 2 cuentas por cobrar en el ERP con el mismo lote, número de vale y autorización que este vale,"
                                        + " y las 2 tienen su importe. El motor no elige entre ellas."))
                .andExpect(jsonPath("$.content[0].diagnostico.queHacer").value(startsWith("Busque en el ERP")));
        mvc.perform(get("/api/v1/cortes/" + corteId + "/errores")
                        .param("motivo", "DIF_VALOR_CENTAVOS")
                        .with(analista))
                .andExpect(jsonPath("$.content[0].valorAx").isNotEmpty())
                .andExpect(jsonPath("$.content[0].diferencia").isNotEmpty())
                .andExpect(jsonPath("$.content[0].diagnostico.porQue").value("Diferencia de valor"))
                .andExpect(jsonPath("$.content[0].diagnostico.quePaso")
                        .value(startsWith("Su cuenta por cobrar en el ERP tiene otro importe: el vale es")))
                .andExpect(jsonPath("$.content[0].diagnostico.queHacer").value(startsWith("Compare el importe")));

        String exportar = "{\"corteId\": " + corteId
                + ", \"fechaContable\": \"2026-12-03\", \"plantillas\": [\"CXC\"], \"confirmarParcial\": ";
        mvc.perform(post("/api/v1/exportaciones")
                        .with(analista)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(exportar + "false}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("ERRORES_ABIERTOS"));
        JsonNode generada = json(mvc.perform(post("/api/v1/exportaciones")
                        .with(analista)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(exportar + "true}"))
                .andExpect(status().isCreated())
                .andReturn());
        JsonNode archivo = generada.path("archivos").get(0);
        assertThat(archivo.path("totalLineas").asInt()).isEqualTo(14);
        MvcResult descarga = mvc.perform(
                        get("/api/v1/exportaciones/" + archivo.path("id").asLong() + "/archivo")
                                .with(analista))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.startsWith("attachment")))
                .andReturn();
        byte[] bytes = descarga.getResponse().getContentAsByteArray();
        assertThat(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)))
                .isEqualTo(archivo.path("hash").stringValue());
        mvc.perform(post("/api/v1/exportaciones")
                        .with(analista)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(exportar + "true}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("EXPORTACION_VIVA_EXISTENTE"));
    }

    @Test
    @DisplayName("CP-003-03-2 Una liquidación sin banco, un tipo desconocido o una página demasiado grande se rechazan")
    void peticionesNoValidas() throws Exception {
        MvcResult sinBanco = cargar("entrega.zip", "LIQUIDACION", null, new byte[] {1, 2, 3});
        assertThat(sinBanco.getResponse().getStatus()).isEqualTo(400);
        assertThat(json(sinBanco).path("detalles").get(0).path("campo").stringValue())
                .isEqualTo("bancoId");
        MvcResult tipo = cargar("entrega.zip", "OTRO", diners, new byte[] {1, 2, 3});
        assertThat(tipo.getResponse().getStatus()).isEqualTo(400);
        MvcResult basura = cargar("entrega.zip", "LIQUIDACION", diners, "no es un zip".getBytes());
        assertThat(basura.getResponse().getStatus()).isEqualTo(200);
        assertThat(json(basura).path("estado").stringValue()).isEqualTo("RECHAZADO");
        assertThat(json(basura).path("porQue").stringValue()).isNotBlank();
        mvc.perform(get("/api/v1/cortes/1/errores").param("size", "501").with(analista))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("PAGINA_DEMASIADO_GRANDE"));
        mvc.perform(get("/api/v1/cortes/1/errores").param("sort", "id,desc").with(analista))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("ORDEN_NO_PERMITIDO"));
    }
}
