package com.veris.conciliacion.api.integracion.rendimiento;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.veris.conciliacion.api.integracion.BaseDeDatosDePrueba;
import com.veris.conciliacion.api.integracion.ConfiguracionDePrueba;
import com.veris.conciliacion.api.sinteticos.GeneradorDeSinteticos;
import com.veris.conciliacion.api.sinteticos.GeneradorDeVolumen;
import com.veris.conciliacion.api.web.comun.UsuarioAutenticado;
import com.veris.conciliacion.batch.aplicacion.catalogos.CatalogoQueryService;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioService;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * REG-01 (PROMPT 22.4; documento 23 de rendimiento): recorre por la API un escenario sintético fijo, de la carga al
 * archivo para el ERP, y deja la huella canónica de sus resultados en {@code target/huella-de-resultados.txt}. Una
 * optimización no cambia los resultados financieros si la huella de su rama es idéntica a la de {@code main} (D-R1,
 * AP-380: el lado A se genera en cada comparación, sin golden file).
 *
 * <p>El escenario tiene dos cortes de Diners con fechas y semillas fijas:
 *
 * <ul>
 *   <li>Los casos del 17-nov (semilla 2), como en la guía de punta a punta: la entrega dos veces (la segunda,
 *       repetida), la preparación, el estado de cuenta con sus tres decisiones (confirmar en bloque, aceptar con
 *       diferencia y elegir el pago), la conciliación, el descarte del rechazo, la diferencia aceptada, el reporte con
 *       el registro de caja y otra autorización, el reproceso y el archivo parcial.
 *   <li>Un volumen del 01-dic (semilla 7): 3.000 vales, 2.000 con su partida y 200 de ellas repetidas (COLISION),
 *       con 1.300 partidas sin vale; el banco paga todo, se concilia y se genera el archivo.
 * </ul>
 *
 * <p>No corre con {@code mvn verify}: se pide con {@code -Dhuella=true}, sola, para que la base de la ejecución sea
 * solo suya. Con {@code -Dhuella.comparar=<huella>} compara la suya con otra, el lado A: si difieren, dice en qué
 * secciones y qué líneas están solo en un lado.
 */
@Tag("rendimiento")
@EnabledIfSystemProperty(named = "huella", matches = "true")
@SpringBootTest(
        properties = {
            ConfiguracionDePrueba.ALMACEN,
            ConfiguracionDePrueba.PACKS_RUTA,
            ConfiguracionDePrueba.PACKS_COMMIT,
            "conciliacion.entrada.tamano=20971520",
            ConfiguracionDePrueba.ENTRADA_FILAS,
            ConfiguracionDePrueba.ENTRADA_MIEMBROS,
            "conciliacion.entrada.zip.descomprimido=67108864",
            ConfiguracionDePrueba.ENTRADA_RELACION,
            "conciliacion.corrida.bloque=500"
        })
@AutoConfigureMockMvc
@DisplayName("REG-01 Huella de resultados antes y después de una optimización (documento 23 de rendimiento)")
class HuellaDeResultadosTest {

    private static final Logger LOG = LoggerFactory.getLogger(HuellaDeResultadosTest.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Duration ESPERA_MAXIMA = Duration.ofMinutes(10);
    private static final Path PACKS = Path.of(ConfiguracionDePrueba.RUTA_PACKS);
    private static final Path HUELLA = Path.of("target", "huella-de-resultados.txt");
    private static final Path DIFERENCIAS = Path.of("target", "huella-diferencias.txt");

    private static final LocalDate CORTE_DE_CASOS = LocalDate.of(2026, 11, 17);
    private static final long SEMILLA_DE_CASOS = 2L;
    private static final LocalDate CORTE_DE_VOLUMEN = LocalDate.of(2026, 12, 1);
    private static final long SEMILLA_DE_VOLUMEN = 7L;
    private static final int FILAS_DEL_VOLUMEN = 3_500;
    private static final LocalDate FECHA_CONTABLE = LocalDate.of(2026, 12, 3);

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

    @Test
    @DisplayName("REG-01 la huella del escenario fijo se escribe y, si se pide, es idéntica a la de otra ejecución")
    void huella() throws Exception {
        analista = sesion("ANALISTA");
        diners = catalogos.idDeBanco("diners").orElseThrow();
        HuellaDeResultados.Antes antes = HuellaDeResultados.Antes.de(jdbc);

        long casos = casos();
        long volumen = volumen();

        List<String> huella = HuellaDeResultados.de(jdbc, antes, List.of(casos, volumen));
        Files.createDirectories(HUELLA.getParent());
        Files.write(HUELLA, huella, StandardCharsets.UTF_8);
        String resumen = HuellaDeResultados.resumen(huella);
        LOG.info("HUELLA {} líneas, SHA-256 {}, en {}", huella.size(), resumen, HUELLA.toAbsolutePath());

        assertThat(huella)
                .as("el escenario dejó vales")
                .anyMatch(linea -> linea.startsWith("## vales (") && !linea.equals("## vales (0)"));
        String otra = System.getProperty("huella.comparar");
        if (otra != null && !otra.isBlank()) {
            comparar(Files.readAllLines(Path.of(otra), StandardCharsets.UTF_8), huella);
        }
    }

    /** Los casos del 17-nov por las tres etapas, con los errores tratados y el archivo parcial. */
    private long casos() throws Exception {
        Path carpeta = Files.createDirectories(salida.resolve("casos"));
        GeneradorDeSinteticos.Resultado sinteticos =
                GeneradorDeSinteticos.generar(PACKS, carpeta, CORTE_DE_CASOS, SEMILLA_DE_CASOS);
        byte[] entrega = Files.readAllBytes(sinteticos.entrega());
        cargar("entrega-casos.zip", "LIQUIDACION", diners, entrega, "VALIDADO");
        cargar("entrega-casos.zip", "LIQUIDACION", diners, entrega, "DUPLICADO");
        long corte = corte(CORTE_DE_CASOS);
        lanzar(corte, "PREPARAR");

        cargar(
                "estado-cuenta-casos.xlsx",
                "ESTADO_CUENTA",
                receptor(),
                GeneradorDeSinteticos.estadoDeCuentaDeLaEntrega(CORTE_DE_CASOS, SEMILLA_DE_CASOS),
                "PROCESADO");
        enviar("/api/v1/cortes/" + corte + "/estado-cuenta/cruzar", "{}");
        enviar("/api/v1/cortes/" + corte + "/estado-cuenta/confirmar-exactos", "{\"revisado\": true}");
        JsonNode estadoDeCuenta = json(
                mvc.perform(get("/api/v1/cortes/" + corte + "/estado-cuenta").with(analista))
                        .andReturn());
        for (JsonNode liquidacion : estadoDeCuenta.path("liquidaciones")) {
            String resultado = liquidacion.path("resultado").stringValue();
            if ("PROPUESTA".equals(resultado)) {
                enviar(
                        "/api/v1/cruces-bancarios/"
                                + liquidacion.path("cruceBancarioId").asLong() + "/confirmar",
                        "{\"justificacion\": \"Diferencia de redondeo del liquidador (REG-01)\"}");
            } else if ("COLISION".equals(resultado)) {
                List<JsonNode> creditos = new ArrayList<>();
                liquidacion.path("creditos").path("movimientos").forEach(creditos::add);
                creditos.sort(Comparator.comparing(
                        credito -> credito.path("documento").stringValue()));
                enviar(
                        "/api/v1/liquidaciones/"
                                + liquidacion.path("liquidacionId").asLong() + "/decidir-acreditacion",
                        "{\"decision\": \"ELEGIR\", \"partidas\": ["
                                + creditos.getFirst().path("partidaId").asLong() + "]}");
            }
        }

        cargar(
                "reporte-casos.xlsx",
                "PARTIDAS_ABIERTAS_ERP",
                null,
                Files.readAllBytes(sinteticos.reporteBc()),
                "PROCESADO");
        lanzar(corte, "CONCILIAR");
        accion(corte, "RECHAZO_BANCO", "DESCARTAR", "{\"justificacion\": \"Rechazado por el liquidador (REG-01)\"}");
        accion(corte, "DIF_VALOR_CENTAVOS", "MARCAR_INVESTIGACION", "{}");
        accion(
                corte,
                "DIF_VALOR_CENTAVOS",
                "ACEPTAR_AJUSTE",
                "{\"justificacion\": \"La diferencia es correcta (REG-01)\", \"importeAlErp\": \"VALE\"}");

        cargar(
                "reporte-casos-con-registro.xlsx",
                "PARTIDAS_ABIERTAS_ERP",
                null,
                GeneradorDeSinteticos.reporteBcConElRegistroDeCajaYOtraAutorizacion(
                        PACKS, CORTE_DE_CASOS, SEMILLA_DE_CASOS),
                "PROCESADO");
        esperar(json(enviar("/api/v1/cortes/" + corte + "/reproceso", "{}"))
                .path("corridaId")
                .asLong());
        exportar(corte);
        return corte;
    }

    /** El volumen del 01-dic: el banco pagó todo y se concilia con un reporte con partidas repetidas. */
    private long volumen() throws Exception {
        GeneradorDeVolumen.Archivos archivos = GeneradorDeVolumen.generar(
                PACKS,
                Files.createDirectories(salida.resolve("volumen")),
                new GeneradorDeVolumen.Pedido(
                        GeneradorDeVolumen.Escenario.REPETIDAS,
                        FILAS_DEL_VOLUMEN,
                        CORTE_DE_VOLUMEN,
                        SEMILLA_DE_VOLUMEN,
                        65_536,
                        20_971_520L));
        cargar("entrega-volumen.zip", "LIQUIDACION", diners, Files.readAllBytes(archivos.entrega()), "VALIDADO");
        long corte = corte(CORTE_DE_VOLUMEN);
        lanzar(corte, "PREPARAR");
        // El banco pagó todas las liquidaciones del corte: así lo hacen las pruebas de volumen
        // (EscenarioDeConciliacion)
        jdbc.update(
                "UPDATE liquidaciones SET estado = 'CONCILIADA_BANCO',"
                        + " fecha_pago_real = coalesce(fecha_pago_real, fecha_pago_teorica, fecha_corte)"
                        + " WHERE corte_id = ? AND estado = 'ABIERTA'",
                corte);
        cargar(
                "reporte-volumen.xlsx",
                "PARTIDAS_ABIERTAS_ERP",
                null,
                Files.readAllBytes(archivos.reporteBc()),
                "PROCESADO");
        lanzar(corte, "CONCILIAR");
        exportar(corte);
        return corte;
    }

    private void cargar(String nombre, String tipo, Long banco, byte[] contenido, String esperado) throws Exception {
        var peticion = multipart("/api/v1/archivos")
                .file(new MockMultipartFile("archivo", nombre, MediaType.APPLICATION_OCTET_STREAM_VALUE, contenido))
                .param("tipo", tipo)
                .with(analista)
                .with(csrf());
        if (banco != null) {
            peticion.param("bancoId", Long.toString(banco));
        }
        MvcResult resultado = mvc.perform(peticion).andReturn();
        assertThat(json(resultado).path("estado").stringValue())
                .as("%s: %s", nombre, resultado.getResponse().getContentAsString())
                .isEqualTo(esperado);
    }

    private long corte(LocalDate fechaHasta) throws Exception {
        for (JsonNode corte : json(mvc.perform(get("/api/v1/cortes")
                        .param("bancoId", Long.toString(diners))
                        .with(analista))
                .andReturn())) {
            if (fechaHasta.toString().equals(corte.path("fechaHasta").stringValue())) {
                return corte.path("corteId").asLong();
            }
        }
        throw new AssertionError("No hay corte de Diners hasta el " + fechaHasta);
    }

    private long receptor() {
        Long receptor = jdbc.queryForObject("SELECT id FROM bancos WHERE codigo = 'pichincha'", Long.class);
        jdbc.update(
                "INSERT INTO cuentas_bancarias (banco_id, numero_cuenta, descripcion) VALUES (?, ?, ?)"
                        + " ON CONFLICT (banco_id, numero_cuenta) DO NOTHING",
                receptor,
                "CTA-SINTETICA-0001",
                "Cuenta sintética de las pruebas");
        return receptor;
    }

    /** Lanza la corrida de una etapa y espera a que termine completada. */
    private void lanzar(long corte, String etapa) throws Exception {
        esperar(json(enviar(
                        "/api/v1/corridas",
                        "{\"bancoId\": " + diners + ", \"corteId\": " + corte + ", \"etapa\": \"" + etapa + "\"}"))
                .path("corridaId")
                .asLong());
    }

    private void esperar(long corrida) throws Exception {
        Instant limite = Instant.now().plus(ESPERA_MAXIMA);
        JsonNode detalle;
        do {
            Thread.sleep(Duration.ofMillis(200));
            detalle = json(mvc.perform(get("/api/v1/corridas/" + corrida).with(analista))
                    .andReturn());
        } while ("EN_EJECUCION".equals(detalle.path("estado").stringValue())
                && Instant.now().isBefore(limite));
        assertThat(detalle.path("estado").stringValue())
                .as("corrida %d", corrida)
                .isEqualTo("COMPLETADA");
    }

    /** Aplica una acción a los errores abiertos de un motivo, de uno en uno y en el orden de la bandeja. */
    private void accion(long corte, String motivo, String accion, String parametros) throws Exception {
        JsonNode errores = json(mvc.perform(get("/api/v1/cortes/" + corte + "/errores")
                        .param("motivo", motivo)
                        .with(analista))
                .andReturn());
        assertThat(errores.path("content").size()).as("errores %s", motivo).isPositive();
        for (JsonNode error : errores.path("content")) {
            JsonNode respuesta = json(enviar(
                    "/api/v1/errores/acciones",
                    "{\"errorIds\": [" + error.path("id").asLong() + "], \"accion\": \"" + accion
                            + "\", \"parametros\": " + parametros + "}"));
            assertThat(respuesta.path("rechazados").size())
                    .as("%s %s: %s", accion, motivo, respuesta)
                    .isZero();
        }
    }

    private void exportar(long corte) throws Exception {
        MvcResult resultado = enviar(
                "/api/v1/exportaciones",
                "{\"corteId\": " + corte + ", \"fechaContable\": \"" + FECHA_CONTABLE
                        + "\", \"plantillas\": [\"CXC\"], \"confirmarParcial\": true}");
        assertThat(resultado.getResponse().getStatus())
                .as("exportar el corte %d: %s", corte, resultado.getResponse().getContentAsString())
                .isEqualTo(201);
    }

    private MvcResult enviar(String ruta, String cuerpo) throws Exception {
        MvcResult resultado = mvc.perform(post(ruta)
                        .with(analista)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cuerpo))
                .andReturn();
        assertThat(resultado.getResponse().getStatus())
                .as("%s: %s", ruta, resultado.getResponse().getContentAsString())
                .isBetween(200, 299);
        return resultado;
    }

    private RequestPostProcessor sesion(String rol) {
        String correo = rol.toLowerCase(java.util.Locale.ROOT) + ".huella@sintetico.invalid";
        long id = usuarios.asegurar(correo, "Prueba " + rol, rol);
        UsuarioAutenticado usuario = new UsuarioAutenticado(id, "Prueba " + rol, rol);
        return authentication(UsernamePasswordAuthenticationToken.authenticated(usuario, null, usuario.autoridades()));
    }

    private static JsonNode json(MvcResult resultado) throws IOException {
        return JSON.readTree(resultado.getResponse().getContentAsString());
    }

    /**
     * Compara las dos huellas sección a sección. Si difieren, deja el detalle en {@code target/huella-diferencias.txt}
     * y falla con su principio.
     */
    private static void comparar(List<String> otra, List<String> esta) throws IOException {
        List<String> diferencias = HuellaDeResultados.diferencias(otra, esta);
        if (diferencias.isEmpty()) {
            LOG.info("HUELLA idéntica a {}", System.getProperty("huella.comparar"));
            return;
        }
        Files.write(DIFERENCIAS, diferencias, StandardCharsets.UTF_8);
        fail(
                "Las huellas difieren (detalle en %s):%n%s",
                DIFERENCIAS.toAbsolutePath(),
                String.join(System.lineSeparator(), diferencias.subList(0, Math.min(40, diferencias.size()))));
    }
}
