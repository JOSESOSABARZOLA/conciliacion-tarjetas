package com.veris.conciliacion.api.integracion.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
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
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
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
// Sin el volcado de MockMvc: lo escribe tras cada petición recorriendo las cabeceras, y en una descarga
// (StreamingResponseBody) el hilo que escribe el archivo aún las completa: ConcurrentModificationException (AP-524)
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@DisplayName("Conciliación contra el estado de cuenta (SCR-011; HU-041)")
class EstadoDeCuentaTest {

    /** Las retenciones de IVA y de renta, inventadas, del primer vale del escenario sintético (AP-260). */
    private static final BigDecimal RETENCIONES_DEL_PRIMER_VALE = new BigDecimal("0.75");

    /** Los importes de `sumas`, de cada liquidación y del corte (AP-286, AP-287). */
    private static final List<String> IMPORTES_DE_LAS_SUMAS =
            List.of("totalVale", "comision", "valorPago", "retencionIva", "retencionRenta");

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
            "CP-041-01-2 El estado de cuenta se carga con su banco receptor, una vez por movimiento, y sin el banco"
                    + " es una petición inválida")
    void carga() throws Exception {
        EscenarioDeConciliacion escenarios = escenarios();
        Escenario escenario = escenarios.preparar(salida);
        long archivo = escenarios.cargarEstadoDeCuenta(escenario);

        assertThat(jdbc.queryForObject("SELECT estado FROM archivos_ingestados WHERE id = ?", String.class, archivo))
                .isEqualTo("PROCESADO");
        Map<String, Object> movimientos = jdbc.queryForMap(
                "SELECT count(*) FILTER (WHERE tipo = 'CREDITO') AS creditos,"
                        + " count(*) FILTER (WHERE tipo = 'DEBITO') AS debitos,"
                        + " count(*) FILTER (WHERE liquidacion_5d IS NOT NULL) AS con_liquidacion"
                        + " FROM partidas_estado_cuenta WHERE archivo_id = ?",
                archivo);
        assertThat(movimientos)
                .as("la comisión y la transferencia que no son de Diners no se cargan (PM-01)")
                .containsEntry("creditos", 5L)
                .containsEntry("debitos", 0L)
                .containsEntry("con_liquidacion", 5L);
        assertThat(jdbc.queryForObject(
                        "SELECT metadatos->'registros'->'excluidos'->>'no-es-del-liquidador' FROM archivos_ingestados"
                                + " WHERE id = ?",
                        String.class,
                        archivo))
                .isEqualTo("2");

        byte[] mismo = GeneradorDeSinteticos.estadoDeCuentaDeLaEntrega(escenario.fechaCorte(), escenario.semilla());
        mvc.perform(multipart("/api/v1/archivos")
                        .file(new MockMultipartFile("archivo", "estado.xlsx", "application/octet-stream", mismo))
                        .param("tipo", "ESTADO_CUENTA")
                        .with(UsuariosDePrueba.sesion(usuarios, "ANALISTA"))
                        .with(csrf()))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName(
            "CP-041-03-1 Cruzar propone la liquidación con un único crédito de sus 5 dígitos, con el mismo monto en"
                    + " verde y con otro en amarillo (tolerancia cero, AP-277); una con varios créditos es colisión y"
                    + " no se asigna sin confirmación (CA-041-03)")
    void cruzar() throws Exception {
        Escenario escenario = preparadoConEstadoDeCuenta();
        List<String> liquidaciones = liquidaciones(escenario);
        int total = liquidaciones.size();

        mvc.perform(cruzar(escenario.corteId(), "ANALISTA"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.propuestas").value(2))
                .andExpect(jsonPath("$.conDiferencia").value(0))
                .andExpect(jsonPath("$.colisiones").value(1))
                .andExpect(jsonPath("$.porCruzar").value(0))
                .andExpect(jsonPath("$.confirmadasConDiferencia").value(0))
                .andExpect(jsonPath("$.semaforo.verde").value(1))
                .andExpect(jsonPath("$.semaforo.amarillo").value(2));

        String vista = mvc.perform(get("/api/v1/cortes/" + escenario.corteId() + "/estado-cuenta")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.creditosSinLiquidacion[*].concepto")
                        .value(hasItem("00000099-DINERS SINTETICO-N2-00000099999")))
                .andReturn()
                .getResponse()
                .getContentAsString();
        Map<String, Object> primera = linea(vista, liquidaciones.getFirst());
        assertThat(primera)
                .containsEntry("resultado", "PROPUESTA")
                .containsEntry("diferencia", "0.00")
                .containsEntry("semaforo", "VERDE")
                .containsEntry("fechaPagoReal", null);
        assertThat(JsonPath.<List<String>>read(vista, "$.liquidaciones[*].origenFechaPago"))
                .as("sin acreditación confirmada, la fecha de pago es la que declara el liquidador (AP-285)")
                .hasSize(total)
                .containsOnly("LIQUIDADOR");
        assertThat(JsonPath.<List<String>>read(vista, "$.liquidaciones[*].fechaPago"))
                .containsOnly(GeneradorDeSinteticos.fechaDePago(escenario.fechaCorte())
                        .toString());
        assertThat(((Map<?, ?>) primera.get("acreditacion")).get("monto")).isEqualTo(primera.get("valorEsperado"));
        assertThat(primera.get("valorEsperado")).isEqualTo(esperado(escenario, liquidaciones.getFirst()));
        assertThat(primera.get("valorEsperado"))
                .as("el banco deposita el valor a pagar menos las retenciones de su primer vale (DIN-15; PM-02)")
                .isEqualTo(valorAPagar(escenario.corteId(), liquidaciones.getFirst())
                        .subtract(RETENCIONES_DEL_PRIMER_VALE)
                        .toPlainString());
        assertThat(linea(vista, liquidaciones.get(1)))
                .as("un centavo de diferencia no se acepta solo: lo decide una persona")
                .containsEntry("resultado", "PROPUESTA")
                .containsEntry("diferencia", "0.01")
                .containsEntry("semaforo", "AMARILLO");
        assertThat(linea(vista, liquidaciones.get(2)))
                .containsEntry("resultado", "COLISION")
                .containsEntry("semaforo", "AMARILLO")
                .containsEntry("acreditacion", null)
                .containsEntry("cruceBancarioId", null);
        int sinPago = JsonPath.<List<Object>>read(
                        vista, "$.liquidaciones[?(@.resultado in ['SIN_ACREDITACION','PENDIENTE_LEGITIMO'])]")
                .size();
        assertThat(sinPago).isEqualTo(total - 3);
        assertThat(JsonPath.<List<String>>read(vista, "$.liquidaciones[?(@.resultado == 'SIN_ACREDITACION')].semaforo"))
                .containsOnly("ROJO");
        assertThat(JsonPath.<List<String>>read(
                        vista, "$.liquidaciones[?(@.resultado == 'PENDIENTE_LEGITIMO')].semaforo"))
                .as("el escenario puede no tener pendientes de fin de mes; los que haya, en gris")
                .allMatch("GRIS"::equals);

        mvc.perform(cruzar(escenario.corteId(), "ANALISTA"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.propuestas").value(2));
        mvc.perform(cruzar(escenario.corteId(), "AUDITOR")).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("CP-041-02-1 Al confirmar, la fecha de pago es la de la acreditación (DIN-13), la liquidación queda"
            + " conciliada con el banco y el movimiento conciliado; no se confirma dos veces")
    void confirmar() throws Exception {
        Escenario escenario = preparadoConEstadoDeCuenta();
        mvc.perform(cruzar(escenario.corteId(), "ANALISTA")).andExpect(status().isOk());
        long cruce = propuesto(escenario, "0.00");

        mvc.perform(tratar(cruce, "confirmar", "{}", "CONTADORA"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resultado").value("CONFIRMADA"))
                .andExpect(jsonPath("$.semaforo").value("VERDE"))
                .andExpect(jsonPath("$.fechaPagoReal")
                        .value(escenario.fechaCorte().plusDays(2).toString()))
                .andExpect(jsonPath("$.fechaPago")
                        .value(escenario.fechaCorte().plusDays(2).toString()))
                .andExpect(jsonPath("$.origenFechaPago").value("ESTADO_DE_CUENTA"));

        Map<String, Object> estados = jdbc.queryForMap(
                "SELECT c.estado AS cruce, q.estado AS liquidacion, q.fecha_pago_real, p.estado_conciliacion AS movimiento"
                        + " FROM cruces_bancarios c"
                        + " JOIN cruce_bancario_liquidaciones l ON l.cruce_bancario_id = c.id"
                        + " JOIN liquidaciones q ON q.id = l.liquidacion_id"
                        + " JOIN cruce_bancario_partidas d ON d.cruce_bancario_id = c.id"
                        + " JOIN partidas_estado_cuenta p ON p.id = d.partida_estado_cuenta_id WHERE c.id = ?",
                cruce);
        assertThat(estados)
                .containsEntry("cruce", "CONFIRMADO")
                .containsEntry("liquidacion", "CONCILIADA_BANCO")
                .containsEntry("movimiento", "CONCILIADA");
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM auditoria WHERE accion = 'CRUCE_BANCARIO_CONFIRMADO' AND registro_id = ?",
                        Integer.class,
                        cruce))
                .isEqualTo(1);
        mvc.perform(tratar(cruce, "confirmar", "{}", "CONTADORA")).andExpect(status().isConflict());
        mvc.perform(tratar(999_999_999L, "confirmar", "{}", "CONTADORA")).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("CP-041-01-4 Tolerancia cero: un crédito con otro monto no se confirma sin justificación; con ella, la"
            + " liquidación queda conciliada con diferencia, en verde, y la diferencia y la justificación quedan en la"
            + " auditoría (CA-041-01; AP-277)")
    void aceptarConDiferencia() throws Exception {
        Escenario escenario = preparadoConEstadoDeCuenta();
        mvc.perform(cruzar(escenario.corteId(), "ANALISTA")).andExpect(status().isOk());
        long cruce = propuesto(escenario, "0.01");

        mvc.perform(tratar(cruce, "confirmar", "{}", "ANALISTA"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.codigo").value("JUSTIFICACION_OBLIGATORIA"));
        mvc.perform(tratar(cruce, "confirmar", "{\"justificacion\":\"   \"}", "ANALISTA"))
                .andExpect(status().isUnprocessableEntity());
        mvc.perform(tratar(cruce, "confirmar", "{\"justificacion\":\"" + "x".repeat(501) + "\"}", "ANALISTA"))
                .andExpect(status().isBadRequest());
        mvc.perform(tratar(cruce, "confirmar", "{\"justificacion\":\" Redondeo del liquidador \"}", "ANALISTA"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resultado").value("CONFIRMADA_CON_DIFERENCIA"))
                .andExpect(jsonPath("$.semaforo").value("VERDE"))
                .andExpect(jsonPath("$.diferencia").value("0.01"))
                .andExpect(jsonPath("$.fechaPagoReal").isNotEmpty());

        mvc.perform(get("/api/v1/cortes/" + escenario.corteId() + "/estado-cuenta")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resumen.confirmadasConDiferencia").value(1))
                .andExpect(jsonPath("$.resumen.semaforo.verde").value(2))
                .andExpect(jsonPath("$.resumen.semaforo.amarillo").value(1));
        assertThat(jdbc.queryForMap(
                        "SELECT contexto->>'diferencia' AS diferencia, contexto->>'justificacion' AS justificacion"
                                + " FROM auditoria WHERE accion = 'CRUCE_BANCARIO_CONFIRMADO' AND registro_id = ?",
                        cruce))
                .containsEntry("diferencia", "0.01")
                .containsEntry("justificacion", "Redondeo del liquidador");
        assertThat(jdbc.queryForObject(
                        "SELECT q.estado FROM cruce_bancario_liquidaciones l JOIN liquidaciones q ON q.id = l.liquidacion_id"
                                + " WHERE l.cruce_bancario_id = ?",
                        String.class,
                        cruce))
                .isEqualTo("CONCILIADA_BANCO");
    }

    @Test
    @DisplayName(
            "CP-041-03-2 Un cruce rechazado queda con su motivo, el movimiento sigue pendiente y cruzar otra vez no"
                    + " lo vuelve a proponer")
    void rechazar() throws Exception {
        Escenario escenario = preparadoConEstadoDeCuenta();
        mvc.perform(cruzar(escenario.corteId(), "ANALISTA")).andExpect(status().isOk());
        long cruce = propuesto(escenario, "0.00");

        mvc.perform(tratar(cruce, "rechazar", "{}", "ANALISTA")).andExpect(status().isBadRequest());
        mvc.perform(tratar(cruce, "rechazar", "{\"motivo\":\"No es el pago de esta liquidación\"}", "ANALISTA"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resultado").value("RECHAZADA"))
                .andExpect(jsonPath("$.semaforo").value("ROJO"))
                .andExpect(jsonPath("$.cruceBancarioId").value(cruce));

        mvc.perform(cruzar(escenario.corteId(), "ANALISTA"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.propuestas").value(1))
                .andExpect(jsonPath("$.rechazadas").value(1));
        assertThat(jdbc.queryForObject(
                        "SELECT p.estado_conciliacion FROM cruce_bancario_partidas d"
                                + " JOIN partidas_estado_cuenta p ON p.id = d.partida_estado_cuenta_id"
                                + " WHERE d.cruce_bancario_id = ?",
                        String.class,
                        cruce))
                .isEqualTo("PENDIENTE");
    }

    @Test
    @DisplayName(
            "CP-041-01-14 Cada liquidación trae sus 5 dígitos y las sumas de sus vales sin rechazados, y el resumen,"
                    + " el control total: lo esperado, lo acreditado, la diferencia, si cuadra y los créditos sin liquidación"
                    + " (CA-041-01; AP-286)")
    void totalesYSumas() throws Exception {
        Escenario escenario = preparadoConEstadoDeCuenta();
        mvc.perform(cruzar(escenario.corteId(), "ANALISTA"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totales.cuadra").isBoolean())
                .andExpect(jsonPath("$.creditosSinLiquidacion.conteo").isNumber());

        String vista = vista(escenario.corteId());
        BigDecimal esperado = BigDecimal.ZERO;
        BigDecimal acreditado = BigDecimal.ZERO;
        Map<String, BigDecimal> sumasDelCorte = new HashMap<>();
        int valesDelCorte = 0;
        for (Map<String, Object> linea : JsonPath.<List<Map<String, Object>>>read(vista, "$.liquidaciones[*]")) {
            String numero = (String) linea.get("numeroLiquidacion");
            Map<?, ?> sumas = (Map<?, ?>) linea.get("sumas");
            assertThat(linea.get("numeroLiquidacion5d")).isEqualTo(numero.substring(numero.length() - 5));
            assertThat(sumas.get("vales")).isEqualTo(valesSinRechazo(escenario.corteId(), numero));
            assertThat(importe(sumas.get("valorPago"))).isEqualByComparingTo(valorAPagar(escenario.corteId(), numero));
            assertThat(importe(sumas.get("totalVale")))
                    .as("total del vale = comisión + valor a pagar (DIN-14)")
                    .isEqualByComparingTo(importe(sumas.get("comision")).add(importe(sumas.get("valorPago"))));
            assertThat(importe(linea.get("valorEsperado")))
                    .as("depósito esperado = valor a pagar − retenciones (DIN-15)")
                    .isEqualByComparingTo(importe(sumas.get("valorPago"))
                            .subtract(importe(sumas.get("retencionIva")))
                            .subtract(importe(sumas.get("retencionRenta"))));
            esperado = esperado.add(importe(linea.get("valorEsperado")));
            valesDelCorte += (Integer) sumas.get("vales");
            for (String campo : IMPORTES_DE_LAS_SUMAS) {
                sumasDelCorte.merge(campo, importe(sumas.get(campo)), BigDecimal::add);
            }
            if (linea.get("acreditacion") instanceof Map<?, ?> credito && !"RECHAZADA".equals(linea.get("resultado"))) {
                acreditado = acreditado.add(importe(credito.get("monto")));
            }
        }
        Map<String, Object> totales = JsonPath.read(vista, "$.resumen.totales");
        assertThat(importe(totales.get("valorEsperado"))).isEqualByComparingTo(esperado);
        assertThat(importe(totales.get("acreditado"))).isEqualByComparingTo(acreditado);
        assertThat(importe(totales.get("diferencia"))).isEqualByComparingTo(acreditado.subtract(esperado));
        assertThat(totales.get("cuadra"))
                .as("el escenario tiene liquidaciones sin acreditación: no cuadra")
                .isEqualTo(false);
        Map<?, ?> sumasTotales = (Map<?, ?>) totales.get("sumas");
        assertThat(sumasTotales.get("vales"))
                .as("las sumas del corte son las de todas sus liquidaciones (AP-287)")
                .isEqualTo(valesDelCorte);
        for (String campo : IMPORTES_DE_LAS_SUMAS) {
            assertThat(importe(sumasTotales.get(campo))).as(campo).isEqualByComparingTo(sumasDelCorte.get(campo));
        }
        List<String> sinLiquidacion = JsonPath.read(vista, "$.creditosSinLiquidacion[*].monto");
        assertThat(JsonPath.<Integer>read(vista, "$.resumen.creditosSinLiquidacion.conteo"))
                .isEqualTo(sinLiquidacion.size());
        assertThat(importe(JsonPath.read(vista, "$.resumen.creditosSinLiquidacion.monto")))
                .isEqualByComparingTo(
                        sinLiquidacion.stream().map(BigDecimal::new).reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    @Test
    @DisplayName("CP-041-01-15 El libro de cuadre se descarga con sus seis hojas: la base normalizada con las columnas"
            + " originales sin datos personales y los cálculos, los rechazados con su causal, la tabla dinámica con las"
            + " cifras del panel, el estado de cuenta y cómo se calcula; los importes son números exactos y la descarga"
            + " queda en la auditoría (AP-286)")
    void libroDeCuadre() throws Exception {
        Escenario escenario = preparadoConEstadoDeCuenta();
        long corte = escenario.corteId();
        mvc.perform(cruzar(corte, "ANALISTA")).andExpect(status().isOk());
        String vista = vista(corte);

        try (Workbook excel = new XSSFWorkbook(new ByteArrayInputStream(libroDescargado(corte)))) {
            List<String> nombres = new ArrayList<>();
            excel.forEach(hoja -> nombres.add(hoja.getSheetName()));
            assertThat(nombres)
                    .containsExactly(
                            "Resumen",
                            "Base normalizada",
                            "Rechazados",
                            "Tabla dinámica",
                            "Estado de cuenta",
                            "Cómo se calcula");

            Sheet base = excel.getSheet("Base normalizada");
            List<String> encabezados = textos(base.getRow(0));
            assertThat(encabezados)
                    .contains(
                            "EUN5NU",
                            "EUEJNR",
                            "EUT7VL",
                            "EUT8VL",
                            "Total Neto Vale (EUT9VL)",
                            "Ret Iva (EUUAVL)",
                            "Ret IRF (EURETE)",
                            "Marca",
                            "T. VALE",
                            "¿Cumple las fórmulas del pack?",
                            "Liquidación (EUEJNR-2)",
                            "BANCO",
                            "Fecha de Pago")
                    .as("la columna del posible nombre del titular nunca se guarda (AP-188)")
                    .doesNotContain("EUFKXT");
            assertThat(base.getLastRowNum()).isEqualTo(vales(corte, false));
            int comision = encabezados.indexOf("EUT8VL");
            int totalVale = encabezados.indexOf("T. VALE");
            BigDecimal sumaDeLaBase = BigDecimal.ZERO;
            for (int fila = 1; fila <= base.getLastRowNum(); fila++) {
                assertThat(base.getRow(fila).getCell(comision).getCellType()).isEqualTo(CellType.NUMERIC);
                sumaDeLaBase = sumaDeLaBase.add(numero(base.getRow(fila).getCell(totalVale)));
                assertThat(base.getRow(fila)
                                .getCell(encabezados.indexOf("Marca"))
                                .getStringCellValue())
                        .isNotBlank();
                assertThat(base.getRow(fila)
                                .getCell(encabezados.indexOf("Fecha de Pago"))
                                .getCellType())
                        .as("sin confirmar el cruce, todavía no hay fecha de pago del banco (AP-398)")
                        .isEqualTo(CellType.BLANK);
            }
            assertThat(base.getLastRowNum()).isGreaterThan(1);
            for (int columna = 0; columna < encabezados.size(); columna++) {
                assertThat(rgb(base, 0, columna))
                        .as("el encabezado, en azul oscuro (AP-400)")
                        .isEqualTo("FF05243F");
                assertThat(rgb(base, 1, columna)).as("la cebra").isEqualTo("FFF5F6F8");
            }
            // Los colores de la analista (AP-398), en las filas sin cebra
            for (int fila = 2; fila <= base.getLastRowNum(); fila += 2) {
                for (String verde : List.of(
                        "Total Neto Vale (EUT9VL)",
                        "Ret Iva (EUUAVL)",
                        "Ret IRF (EURETE)",
                        "T. VALE",
                        "BANCO",
                        "Fecha de Pago")) {
                    assertThat(fondo(base, fila, encabezados.indexOf(verde)))
                            .as(verde)
                            .isEqualTo(IndexedColors.LIGHT_GREEN.getIndex());
                }
                assertThat(fondo(base, fila, encabezados.indexOf("Marca"))).isEqualTo(IndexedColors.YELLOW.getIndex());
                assertThat(fondo(base, fila, encabezados.indexOf("EUT8VL")))
                        .isEqualTo(IndexedColors.AUTOMATIC.getIndex());
            }

            Sheet rechazados = excel.getSheet("Rechazados");
            assertThat(rechazados.getLastRowNum()).isEqualTo(vales(corte, true));
            assertThat(textos(rechazados.getRow(0))).contains("Causal", "Descripción de la causal");

            Sheet tabla = excel.getSheet("Tabla dinámica");
            int liquidaciones =
                    JsonPath.<List<Object>>read(vista, "$.liquidaciones[*]").size();
            assertThat(tabla.getLastRowNum()).isEqualTo(liquidaciones + 1);
            Row total = tabla.getRow(tabla.getLastRowNum());
            assertThat(total.getCell(0).getStringCellValue()).isEqualTo("Total");
            assertThat(numero(total.getCell(2)))
                    .as("el total del vale de la tabla dinámica es la suma de la base")
                    .isEqualByComparingTo(sumaDeLaBase);
            assertThat(numero(total.getCell(7)))
                    .as("las mismas cifras que el panel")
                    .isEqualByComparingTo(importe(JsonPath.read(vista, "$.resumen.totales.valorEsperado")));
            assertThat(total.getLastCellNum()).as("nueve columnas (AP-399)").isEqualTo((short) 9);
            assertThat(total.getCell(8).getStringCellValue()).isEqualTo("No cuadra");
            for (int columna = 0; columna < 8; columna++) {
                assertThat(rgb(tabla, 0, columna)).isEqualTo("FF05243F");
                assertThat(rgb(tabla, tabla.getLastRowNum(), columna)).isEqualTo("FFE6EEFD");
            }
            assertThat(rgb(tabla, tabla.getLastRowNum(), 8))
                    .as("no cuadra: en rojo")
                    .isEqualTo("FFFDE8E7");
            Sheet resumen = excel.getSheet("Resumen");
            assertThat(resumen.getRow(0).getCell(0).getStringCellValue()).startsWith("Libro de cuadre · ");
            assertThat(textos(resumen.getRow(3))).containsExactly("Dato", "Cantidad", "Importe", "Detalle");
            Map<String, Row> control = new HashMap<>();
            excel.getSheet("Resumen").forEach(fila -> control.put(textos(fila).getFirst(), fila));
            assertThat(numero(control.get("Acreditado a las liquidaciones").getCell(2)))
                    .as("el control con el banco sigue en el resumen")
                    .isEqualByComparingTo(importe(JsonPath.read(vista, "$.resumen.totales.acreditado")));
            assertThat(control.get("Control").getCell(3).getStringCellValue()).startsWith("No cuadra");

            Sheet banco = excel.getSheet("Estado de cuenta");
            List<String> liquidacionesDelBanco = new ArrayList<>();
            for (int fila = 1; fila <= banco.getLastRowNum(); fila++) {
                liquidacionesDelBanco.add(textos(banco.getRow(fila)).get(7));
            }
            assertThat(liquidacionesDelBanco).contains(liquidaciones(escenario).getFirst());
        }

        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM auditoria WHERE accion = 'EXPORTABLE_DESCARGADO' AND tabla = 'cortes'"
                                + " AND registro_id = ? AND contexto->>'reporte' = 'cuadre'",
                        Integer.class,
                        corte))
                .isOne();
        mvc.perform(get(libro(999_999_999L)).with(UsuariosDePrueba.sesion(usuarios, "ANALISTA")))
                .andExpect(status().isNotFound());
        mvc.perform(get(libro(corte))).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("CP-041-01-20 En el libro, la hoja del estado de cuenta lleva todos los movimientos del liquidador con"
            + " las sumas de la tabla dinámica en los que cruzan, lo que decidió cada persona en Observaciones y el"
            + " total de los que cruzan, igual a lo acreditado del panel (AP-291)")
    void hojaDelEstadoDeCuenta() throws Exception {
        Escenario escenario = preparadoConEstadoDeCuenta();
        long corte = escenario.corteId();
        mvc.perform(cruzar(corte, "ANALISTA")).andExpect(status().isOk());
        mvc.perform(tratar(
                        propuesto(escenario, "0.01"),
                        "confirmar",
                        "{\"justificacion\":\"Redondeo del banco\"}",
                        "ANALISTA"))
                .andExpect(status().isOk());
        mvc.perform(tratar(
                        propuesto(escenario, "0.00"),
                        "rechazar",
                        "{\"motivo\":\"No es el pago de esta liquidación\"}",
                        "ANALISTA"))
                .andExpect(status().isOk());
        String vista = vista(corte);

        try (Workbook excel = new XSSFWorkbook(new ByteArrayInputStream(libroDescargado(corte)))) {
            assertThat(fechasDePagoDeLaBase(excel.getSheet("Base normalizada")))
                    .as("solo los vales de la liquidación confirmada, con la fecha de su crédito (DIN-13; AP-398)")
                    .containsExactlyElementsOf(jdbc.queryForList(
                            "SELECT DISTINCT l.fecha_pago_real::text FROM liquidaciones l WHERE l.corte_id = ?"
                                    + " AND l.fecha_pago_real IS NOT NULL",
                            String.class,
                            corte));
            Sheet banco = excel.getSheet("Estado de cuenta");
            assertThat(textos(banco.getRow(0)))
                    .containsExactly(
                            "Fecha",
                            "Tipo",
                            "Concepto",
                            "Documento",
                            "Monto",
                            "Liquidación (5 dígitos)",
                            "¿Cruza?",
                            "EUEJNR",
                            "Suma de BANCO",
                            "Suma de EUT8VL",
                            "Suma de EUUAVL",
                            "Suma de T. VALE",
                            "Diferencia (Monto − Suma de BANCO)",
                            "Observaciones");
            Integer movimientos = jdbc.queryForObject(
                    "SELECT count(*) FROM partidas_estado_cuenta WHERE estado_conciliacion <> 'ANULADA'",
                    Integer.class);
            assertThat(banco.getLastRowNum())
                    .as("todos los movimientos y el total")
                    .isEqualTo(movimientos + 1);
            List<String> observaciones = new ArrayList<>();
            BigDecimal bancoDeLosQueCruzan = BigDecimal.ZERO;
            for (int fila = 1; fila < banco.getLastRowNum(); fila++) {
                List<String> textos = textos(banco.getRow(fila));
                observaciones.add(textos.get(13));
                if ("Sí".equals(textos.get(6))) {
                    bancoDeLosQueCruzan =
                            bancoDeLosQueCruzan.add(numero(banco.getRow(fila).getCell(8)));
                }
            }
            assertThat(observaciones).contains("Confirmado con diferencia: Redondeo del banco");
            assertThat(observaciones)
                    .anyMatch(texto -> texto.startsWith("Rechazado para la liquidación")
                            && texto.endsWith(": No es el pago de esta liquidación"));
            Row total = banco.getRow(banco.getLastRowNum());
            assertThat(total.getCell(0).getStringCellValue()).isEqualTo("Total de los que cruzan");
            assertThat(numero(total.getCell(4)))
                    .as("lo acreditado del panel, sin el crédito rechazado")
                    .isEqualByComparingTo(importe(JsonPath.read(vista, "$.resumen.totales.acreditado")));
            assertThat(numero(total.getCell(8))).isEqualByComparingTo(bancoDeLosQueCruzan);
        }
    }

    private static String rgb(Sheet hoja, int fila, int columna) {
        return ((XSSFCellStyle) hoja.getRow(fila).getCell(columna).getCellStyle())
                .getFillForegroundColorColor()
                .getARGBHex();
    }

    private static short fondo(Sheet hoja, int fila, int columna) {
        return hoja.getRow(fila).getCell(columna).getCellStyle().getFillForegroundColor();
    }

    /** Las fechas de pago distintas de los vales que ya la tienen. */
    private static Set<String> fechasDePagoDeLaBase(Sheet base) {
        int columna = textos(base.getRow(0)).indexOf("Fecha de Pago");
        Set<String> fechas = new TreeSet<>();
        for (int fila = 1; fila <= base.getLastRowNum(); fila++) {
            Cell celda = base.getRow(fila).getCell(columna);
            if (celda.getCellType() != CellType.BLANK) {
                fechas.add(celda.getStringCellValue());
            }
        }
        return fechas;
    }

    /** La descarga es asíncrona: se espera a que termine antes de leer el libro. */
    private byte[] libroDescargado(long corte) throws Exception {
        MvcResult iniciada = mvc.perform(get(libro(corte)).with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(request().asyncStarted())
                .andReturn();
        return mvc.perform(asyncDispatch(iniciada))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray();
    }

    @Test
    @DisplayName(
            "CP-050-01-14 La tarjeta del tablero dice cuántas liquidaciones del corte concilió una persona y cuántas"
                    + " hay de cada color, con las mismas cifras que SCR-011 (CA-050-01; AP-286)")
    void tablero() throws Exception {
        Escenario escenario = preparadoConEstadoDeCuenta();
        long corte = escenario.corteId();
        mvc.perform(cruzar(corte, "ANALISTA")).andExpect(status().isOk());
        mvc.perform(tratar(propuesto(escenario, "0.00"), "confirmar", "{}", "ANALISTA"))
                .andExpect(status().isOk());
        String vista = vista(corte);
        String semana = jdbc.queryForObject("SELECT fecha_desde FROM cortes WHERE id = ?", String.class, corte);

        String tablero = mvc.perform(get("/api/v1/dashboard")
                        .param("semana", semana)
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        List<Map<String, Object>> cuentas =
                JsonPath.read(tablero, "$.tarjetas[?(@.corteId == " + corte + ")].estadoCuenta");
        assertThat(cuentas).hasSize(1);
        Map<String, Object> cuenta = cuentas.getFirst();
        assertThat(cuenta)
                .containsEntry(
                        "liquidaciones",
                        JsonPath.<List<Object>>read(vista, "$.liquidaciones[*]").size())
                .containsEntry("conciliadas", 1)
                .containsEntry("semaforo", JsonPath.read(vista, "$.resumen.semaforo"));
        assertThat(JsonPath.<Integer>read(vista, "$.resumen.confirmadas")).isOne();
    }

    @Test
    @DisplayName("CP-041-01-37 Cada liquidación lleva la fecha de su vale más antiguo y la del más reciente, tal como"
            + " constan en el archivo; su fecha de corte no cambia (AP-442)")
    void fechasDeLosValesDeCadaLiquidacion() throws Exception {
        Escenario escenario = preparadoConEstadoDeCuenta();
        String vista = vista(escenario.corteId());
        List<Map<String, Object>> lineas = JsonPath.read(vista, "$.liquidaciones[*]");
        assertThat(lineas).isNotEmpty();
        for (Map<String, Object> linea : lineas) {
            long liquidacion = ((Number) linea.get("liquidacionId")).longValue();
            Map<String, Object> deLosVales = jdbc.queryForMap(
                    "SELECT min(fecha_transaccion)::text AS desde, max(fecha_transaccion)::text AS hasta"
                            + " FROM transacciones_canonicas WHERE liquidacion_id = ? AND estado <> 'ANULADA'",
                    liquidacion);
            String fechaCorte = jdbc.queryForObject(
                    "SELECT fecha_corte::text FROM liquidaciones WHERE id = ?", String.class, liquidacion);
            assertThat(linea)
                    .as("liquidación %s", linea.get("numeroLiquidacion"))
                    .containsEntry("valesDesde", deLosVales.get("desde"))
                    .containsEntry("valesHasta", deLosVales.get("hasta"))
                    .containsEntry("fechaCorte", fechaCorte);
        }
    }

    @Test
    @DisplayName("CP-041-04-1 Un movimiento bancario recibido no se modifica")
    void movimientoInmutable() throws Exception {
        EscenarioDeConciliacion escenarios = escenarios();
        long archivo = escenarios.cargarEstadoDeCuenta(escenarios.preparar(salida));

        assertThatThrownBy(() -> jdbc.update(
                        "UPDATE partidas_estado_cuenta SET valor = valor + 1 WHERE archivo_id = ?", archivo))
                // El rol de la aplicación solo puede cambiar el estado de conciliación (V004); el trigger de V002 es la
                // segunda barrera
                .hasMessageContaining("partidas_estado_cuenta");
    }

    private EscenarioDeConciliacion escenarios() {
        return new EscenarioDeConciliacion(ingesta, corridas, usuariosConsulta, jdbc);
    }

    @Test
    @DisplayName(
            "CP-041-01-21 Con liquidaciones por decidir frente al estado de cuenta, la conciliación con las cuentas"
                    + " por cobrar espera al banco (BANCO_PENDIENTE), y el resumen dice cuántas faltan"
                    + " (AP-293)")
    void bancoPendiente() throws Exception {
        EscenarioDeConciliacion escenarios = escenarios();
        Escenario escenario = escenarios.preparar(salida);
        long corteId = escenario.corteId();
        escenarios.prepararElCorte(escenario);
        escenarios.cargarEstadoDeCuenta(escenario);

        // Las dos propuestas esperan una decisión; la liquidación con varias acreditaciones no (AP-295)
        mvc.perform(cruzar(corteId, "ANALISTA"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bancoListo").value(false))
                .andExpect(jsonPath("$.liquidacionesPorDecidir").value(2))
                .andExpect(jsonPath("$.colisiones").value(1));
        mvc.perform(post("/api/v1/corridas")
                        .with(UsuariosDePrueba.sesion(usuarios, "ANALISTA"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bancoId\": " + diners() + ", \"corteId\": " + corteId
                                + ", \"etapa\": \"CONCILIAR\"}"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.codigo").value("BANCO_PENDIENTE"));
        mvc.perform(post("/api/v1/exportaciones")
                        .with(UsuariosDePrueba.sesion(usuarios, "ANALISTA"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"corteId\": " + corteId + ", \"fechaContable\": \"2026-12-03\","
                                + " \"plantillas\": [\"CXC\"], \"confirmarParcial\": true}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("TRANSICION_INVALIDA"));
        mvc.perform(get("/api/v1/cortes/" + corteId).with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.etapas.preparada").value(true))
                .andExpect(jsonPath("$.etapas.bancoListo").value(false))
                .andExpect(jsonPath("$.etapas.liquidacionesPorDecidir").value(2))
                .andExpect(jsonPath("$.etapas.conciliada").value(false))
                .andExpect(jsonPath("$.etapas.valesEsperandoBanco").value(18));

        mvc.perform(tratar(propuesto(escenario, "0.00"), "confirmar", "{}", "ANALISTA"))
                .andExpect(status().isOk());

        mvc.perform(get("/api/v1/cortes/" + corteId + "/estado-cuenta")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resumen.liquidacionesPorDecidir").value(1))
                .andExpect(jsonPath("$.resumen.bancoListo").value(false));
    }

    @Test
    @DisplayName("AP-411 Sin ningún estado de cuenta, el banco no está listo aunque no haya nada por decidir: no se"
            + " concilia, no hay plantilla ni archivo para el ERP, y se dice que falta cargarlo")
    void sinEstadoDeCuenta() throws Exception {
        EscenarioDeConciliacion escenarios = escenarios();
        Escenario escenario = escenarios.preparar(salida);
        long corteId = escenario.corteId();
        escenarios.prepararElCorte(escenario);
        // La base es de todas las pruebas: en otro año, ningún estado de cuenta suyo trae créditos en sus fechas
        jdbc.update(
                "UPDATE cortes SET fecha_desde = fecha_desde - INTERVAL '40 years',"
                        + " fecha_hasta = fecha_hasta - INTERVAL '40 years' WHERE id = ?",
                corteId);

        bancoSinEstadoDeCuenta(corteId);
        mvc.perform(post("/api/v1/corridas")
                        .with(UsuariosDePrueba.sesion(usuarios, "ANALISTA"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bancoId\": " + diners() + ", \"corteId\": " + corteId
                                + ", \"etapa\": \"CONCILIAR\"}"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.codigo").value("BANCO_PENDIENTE"))
                .andExpect(content().string(containsString("Falta cargar el estado de cuenta")));
        mvc.perform(get("/api/v1/cortes/" + corteId + "/plantilla.xlsx")
                        .with(UsuariosDePrueba.sesion(usuarios, "ANALISTA")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("BANCO_PENDIENTE"))
                .andExpect(content().string(containsString("Falta cargar el estado de cuenta")));

        // Con alguna liquidación pagada hubo un estado de cuenta: se concilia. Si ya no queda ninguna, vuelve a faltar
        escenarios.darPorPagadas(corteId);
        escenarios.conciliarConLasCuentasPorCobrar(corteId);
        jdbc.update("UPDATE liquidaciones SET estado = 'ABIERTA' WHERE corte_id = ?", corteId);
        bancoSinEstadoDeCuenta(corteId);
        mvc.perform(post("/api/v1/exportaciones")
                        .with(UsuariosDePrueba.sesion(usuarios, "ANALISTA"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"corteId\": " + corteId + ", \"fechaContable\": \"2026-12-03\","
                                + " \"plantillas\": [\"CXC\"], \"confirmarParcial\": true}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("BANCO_PENDIENTE"));
    }

    private void bancoSinEstadoDeCuenta(long corteId) throws Exception {
        mvc.perform(get("/api/v1/cortes/" + corteId).with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.etapas.bancoListo").value(false))
                .andExpect(jsonPath("$.etapas.liquidacionesPorDecidir").value(0));
        assertThat(JsonPath.<Boolean>read(vista(corteId), "$.resumen.bancoListo"))
                .isFalse();
    }

    @Test
    @DisplayName("CP-041-01-22 Una liquidación con varias acreditaciones posibles no bloquea el corte: con las demás"
            + " decididas, el banco está listo, la conciliación con las cuentas por cobrar cruza lo que el banco"
            + " pagó y sus vales siguen esperando al banco, en amarillo (AP-295)")
    void variasAcreditacionesNoBloquean() throws Exception {
        Escenario escenario = preparadoConEstadoDeCuenta();
        long corteId = escenario.corteId();
        String conVarias = liquidaciones(escenario).get(2);
        mvc.perform(cruzar(corteId, "ANALISTA")).andExpect(status().isOk());
        mvc.perform(tratar(propuesto(escenario, "0.00"), "confirmar", "{}", "ANALISTA"))
                .andExpect(status().isOk());
        mvc.perform(tratar(
                        propuesto(escenario, "0.01"),
                        "confirmar",
                        "{\"justificacion\":\"Redondeo del liquidador\"}",
                        "ANALISTA"))
                .andExpect(status().isOk());

        String vista = vista(corteId);
        assertThat(linea(vista, conVarias))
                .containsEntry("resultado", "COLISION")
                .containsEntry("semaforo", "AMARILLO");
        assertThat(JsonPath.<Integer>read(vista, "$.resumen.colisiones")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(vista, "$.resumen.liquidacionesPorDecidir"))
                .isZero();
        assertThat(JsonPath.<Boolean>read(vista, "$.resumen.bancoListo")).isTrue();

        long corrida = escenarios().conciliarConLasCuentasPorCobrar(corteId);
        assertThat(jdbc.queryForObject("SELECT estado FROM corridas WHERE id = ?", String.class, corrida))
                .isEqualTo("COMPLETADA");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM matches WHERE corrida_id = ?", Integer.class, corrida))
                .as("cruza los vales de las dos liquidaciones confirmadas")
                .isPositive();
        assertThat(jdbc.queryForList(
                        "SELECT DISTINCT t.estado FROM transacciones_canonicas t"
                                + " JOIN liquidaciones l ON l.id = t.liquidacion_id"
                                + " WHERE l.corte_id = ? AND l.numero_liquidacion = ? AND NOT t.es_rechazo",
                        String.class,
                        corteId,
                        conVarias))
                .as("los vales de la liquidación con varias acreditaciones esperan al banco")
                .containsExactly("NORMALIZADA");
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM matches m JOIN transacciones_canonicas t ON t.id = m.transaccion_id"
                                + " JOIN liquidaciones l ON l.id = t.liquidacion_id"
                                + " WHERE m.corrida_id = ? AND l.numero_liquidacion = ?",
                        Integer.class,
                        corrida,
                        conVarias))
                .isZero();
        mvc.perform(get("/api/v1/cortes/" + corteId).with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.etapas.bancoListo").value(true))
                .andExpect(jsonPath("$.etapas.liquidacionesPorDecidir").value(0))
                .andExpect(jsonPath("$.etapas.conciliada").value(true));
    }

    @Test
    @DisplayName(
            "CP-041-01-24 Una liquidación con varias acreditaciones posibles muestra sus créditos, con su suma y su"
                    + " diferencia con lo esperado, y el corte dice cuántas hay por revisar (AP-296)")
    void variasAcreditacionesALaVista() throws Exception {
        Escenario escenario = preparadoConEstadoDeCuenta();
        long corteId = escenario.corteId();
        String conVarias = liquidaciones(escenario).get(2);
        BigDecimal esperado = new BigDecimal(esperado(escenario, conVarias));
        mvc.perform(cruzar(corteId, "ANALISTA")).andExpect(status().isOk());

        String vista = vista(corteId);
        Map<String, Object> linea = linea(vista, conVarias);
        assertThat(linea).containsEntry("resultado", "COLISION").containsEntry("acreditacion", null);
        List<String> documentos = JsonPath.read(
                vista,
                "$.liquidaciones[?(@.numeroLiquidacion == '" + conVarias + "')].creditos.movimientos[*].documento");
        assertThat(documentos).containsExactly("DOC-SINT-2", "DOC-SINT-102");
        Map<String, Object> creditos = creditos(vista, conVarias);
        assertThat(importe(creditos.get("suma"))).isEqualByComparingTo(esperado.add(esperado));
        assertThat(importe(creditos.get("diferencia"))).isEqualByComparingTo(esperado);
        assertThat(linea(vista, liquidaciones(escenario).get(0)))
                .as("con un solo crédito, va en acreditacion")
                .containsEntry("creditos", null);
        mvc.perform(get("/api/v1/cortes/" + corteId).with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.etapas.liquidacionesPorRevisar").value(1));
    }

    @Test
    @DisplayName(
            "CP-041-01-25 Elegir uno de los créditos posibles como el pago concilia la liquidación con el banco con"
                    + " la fecha de ese crédito, concilia el movimiento y queda en la auditoría; no se decide dos veces, y"
                    + " el auditor no decide (AP-296)")
    void elegirUnCredito() throws Exception {
        Escenario escenario = preparadoConEstadoDeCuenta();
        long corteId = escenario.corteId();
        String conVarias = liquidaciones(escenario).get(2);
        mvc.perform(cruzar(corteId, "ANALISTA")).andExpect(status().isOk());
        String vista = vista(corteId);
        long liquidacion = liquidacionId(vista, conVarias);
        long segundo = partida(vista, conVarias, "DOC-SINT-102");

        mvc.perform(decidir(liquidacion, "{\"decision\":\"ELEGIR\",\"partidas\":[" + segundo + "]}", "AUDITOR"))
                .andExpect(status().isForbidden());
        mvc.perform(decidir(liquidacion, "{\"decision\":\"ELEGIR\",\"partidas\":[" + segundo + "]}", "ANALISTA"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resultado").value("CONFIRMADA"))
                .andExpect(jsonPath("$.semaforo").value("VERDE"))
                .andExpect(jsonPath("$.acreditacion.documento").value("DOC-SINT-102"))
                .andExpect(jsonPath("$.creditos").doesNotExist())
                .andExpect(jsonPath("$.fechaPagoReal")
                        .value(escenario.fechaCorte().plusDays(3).toString()));

        assertThat(jdbc.queryForObject("SELECT estado FROM liquidaciones WHERE id = ?", String.class, liquidacion))
                .isEqualTo("CONCILIADA_BANCO");
        assertThat(jdbc.queryForObject(
                        "SELECT estado_conciliacion FROM partidas_estado_cuenta WHERE id = ?", String.class, segundo))
                .isEqualTo("CONCILIADA");
        Map<String, Object> cruce = jdbc.queryForMap(
                "SELECT c.id, c.tipo, c.estado FROM cruces_bancarios c"
                        + " JOIN cruce_bancario_liquidaciones l ON l.cruce_bancario_id = c.id"
                        + " WHERE l.liquidacion_id = ?",
                liquidacion);
        assertThat(cruce).containsEntry("tipo", "MANUAL").containsEntry("estado", "CONFIRMADO");
        assertThat(jdbc.queryForObject(
                        "SELECT contexto->>'decision' FROM auditoria WHERE accion = 'CRUCE_BANCARIO_CONFIRMADO'"
                                + " AND registro_id = ?",
                        String.class,
                        cruce.get("id")))
                .isEqualTo("ELEGIR");
        mvc.perform(decidir(liquidacion, "{\"decision\":\"ELEGIR\",\"partidas\":[" + segundo + "]}", "ANALISTA"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("TRANSICION_INVALIDA"));
        mvc.perform(get("/api/v1/cortes/" + corteId).with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.etapas.liquidacionesPorRevisar").value(0));
        mvc.perform(decidir(999_999_999L, "{\"decision\":\"NINGUNA\",\"motivo\":\"x\"}", "ANALISTA"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("CP-041-01-26 El pago partido en varios créditos se elige junto: sin diferencia no pide justificación;"
            + " la fecha de pago es la del último crédito; lo elegido debe ser de los posibles, sin repetir; y en el"
            + " libro todos cruzan y la liquidación se suma una vez (AP-296)")
    void pagoEnVariosCreditos() throws Exception {
        Escenario escenario = preparadoConEstadoDeCuenta();
        long corteId = escenario.corteId();
        escenarios().cargarEstadoDeCuentaConPagoPartido(escenario);
        String conVarias = liquidaciones(escenario).get(2);
        BigDecimal esperado = new BigDecimal(esperado(escenario, conVarias));
        mvc.perform(cruzar(corteId, "ANALISTA")).andExpect(status().isOk());
        String vista = vista(corteId);
        long liquidacion = liquidacionId(vista, conVarias);
        long entero = partida(vista, conVarias, "DOC-SINT-2");
        long primeraParte = partida(vista, conVarias, "DOC-SINT-202");
        long segundaParte = partida(vista, conVarias, "DOC-SINT-302");
        List<Number> deOtra = JsonPath.read(
                vista,
                "$.liquidaciones[?(@.numeroLiquidacion == '"
                        + liquidaciones(escenario).get(0) + "')].acreditacion.partidaId");
        assertThat(deOtra).hasSize(1);

        mvc.perform(decidir(liquidacion, "{\"decision\":\"ELEGIR\",\"partidas\":[]}", "ANALISTA"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.codigo").value("ACREDITACION_NO_VALIDA"));
        mvc.perform(decidir(
                        liquidacion,
                        "{\"decision\":\"ELEGIR\",\"partidas\":[" + primeraParte + "," + primeraParte + "]}",
                        "ANALISTA"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.codigo").value("ACREDITACION_NO_VALIDA"));
        mvc.perform(decidir(
                        liquidacion, "{\"decision\":\"ELEGIR\",\"partidas\":[" + deOtra.getFirst() + "]}", "ANALISTA"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.codigo").value("ACREDITACION_NO_VALIDA"));
        mvc.perform(decidir(
                        liquidacion,
                        "{\"decision\":\"ELEGIR\",\"partidas\":[" + entero + "," + primeraParte + "]}",
                        "ANALISTA"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.codigo").value("JUSTIFICACION_OBLIGATORIA"));

        String elegida = mvc.perform(decidir(
                        liquidacion,
                        "{\"decision\":\"ELEGIR\",\"partidas\":[" + segundaParte + "," + primeraParte + "]}",
                        "CONTADORA"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resultado").value("CONFIRMADA"))
                .andExpect(jsonPath("$.semaforo").value("VERDE"))
                .andExpect(jsonPath("$.acreditacion").doesNotExist())
                .andExpect(jsonPath("$.creditos.movimientos[*].documento")
                        .value(org.hamcrest.Matchers.contains("DOC-SINT-202", "DOC-SINT-302")))
                .andExpect(jsonPath("$.fechaPagoReal")
                        .value(escenario.fechaCorte().plusDays(5).toString()))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(importe(JsonPath.read(elegida, "$.creditos.suma"))).isEqualByComparingTo(esperado);
        assertThat(importe(JsonPath.read(elegida, "$.creditos.diferencia"))).isZero();
        assertThat(importe(JsonPath.read(elegida, "$.diferencia"))).isZero();
        assertThat(jdbc.queryForList(
                        "SELECT estado_conciliacion FROM partidas_estado_cuenta WHERE id IN (?, ?, ?)",
                        String.class,
                        primeraParte,
                        segundaParte,
                        entero))
                .containsExactlyInAnyOrder("CONCILIADA", "CONCILIADA", "PENDIENTE");

        String despues = vista(corteId);
        try (Workbook excel = new XSSFWorkbook(new ByteArrayInputStream(libroDescargado(corteId)))) {
            Sheet banco = excel.getSheet("Estado de cuenta");
            List<List<String>> delPago = new ArrayList<>();
            BigDecimal bancoDeLosQueCruzan = BigDecimal.ZERO;
            for (int fila = 1; fila < banco.getLastRowNum(); fila++) {
                List<String> textos = textos(banco.getRow(fila));
                if ("Sí".equals(textos.get(6)) && conVarias.equals(textos.get(7))) {
                    delPago.add(textos);
                }
                if ("Sí".equals(textos.get(6)) && !textos.get(8).isEmpty()) {
                    bancoDeLosQueCruzan =
                            bancoDeLosQueCruzan.add(numero(banco.getRow(fila).getCell(8)));
                }
            }
            assertThat(delPago).as("los dos créditos del pago cruzan").hasSize(2);
            assertThat(delPago.get(0).get(13)).startsWith("Confirmado. Pago en 2 créditos");
            assertThat(delPago.get(1).get(8)).as("las sumas van una vez").isEmpty();
            assertThat(delPago.get(1).get(13)).startsWith("Parte del mismo pago");
            Row total = banco.getRow(banco.getLastRowNum());
            assertThat(numero(total.getCell(4)))
                    .as("lo acreditado del panel, con el pago entero")
                    .isEqualByComparingTo(importe(JsonPath.read(despues, "$.resumen.totales.acreditado")));
            assertThat(numero(total.getCell(8))).isEqualByComparingTo(bancoDeLosQueCruzan);
        }
    }

    @Test
    @DisplayName("CP-041-01-27 Si ninguno de los créditos posibles es el pago, se descartan con su motivo, obligatorio:"
            + " la liquidación queda sin acreditación, sus vales esperan al banco y el libro dice para quién se"
            + " descartaron (AP-296)")
    void ningunoEsElPago() throws Exception {
        Escenario escenario = preparadoConEstadoDeCuenta();
        long corteId = escenario.corteId();
        String conVarias = liquidaciones(escenario).get(2);
        mvc.perform(cruzar(corteId, "ANALISTA")).andExpect(status().isOk());
        long liquidacion = liquidacionId(vista(corteId), conVarias);

        mvc.perform(decidir(liquidacion, "{\"decision\":\"NINGUNA\",\"motivo\":\"  \"}", "ANALISTA"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.codigo").value("MOTIVO_OBLIGATORIO"));
        mvc.perform(decidir(
                        liquidacion,
                        "{\"decision\":\"NINGUNA\",\"motivo\":\"Son de otra liquidación del liquidador\"}",
                        "ANALISTA"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resultado")
                        .value(org.hamcrest.Matchers.oneOf("SIN_ACREDITACION", "PENDIENTE_LEGITIMO")))
                .andExpect(jsonPath("$.acreditacion").doesNotExist())
                .andExpect(jsonPath("$.creditos.movimientos.length()").value(2))
                .andExpect(jsonPath("$.cruceBancarioId").isNumber());
        assertThat(jdbc.queryForObject("SELECT estado FROM liquidaciones WHERE id = ?", String.class, liquidacion))
                .isNotEqualTo("CONCILIADA_BANCO");
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM auditoria a JOIN cruce_bancario_liquidaciones l"
                                + " ON l.cruce_bancario_id = a.registro_id"
                                + " WHERE a.accion = 'CRUCE_BANCARIO_RECHAZADO' AND l.liquidacion_id = ?"
                                + " AND a.contexto->>'motivo' = 'Son de otra liquidación del liquidador'",
                        Integer.class,
                        liquidacion))
                .isEqualTo(1);
        mvc.perform(decidir(liquidacion, "{\"decision\":\"NINGUNA\",\"motivo\":\"otra vez\"}", "ANALISTA"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("TRANSICION_INVALIDA"));
        mvc.perform(get("/api/v1/cortes/" + corteId).with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.etapas.liquidacionesPorRevisar").value(0));

        try (Workbook excel = new XSSFWorkbook(new ByteArrayInputStream(libroDescargado(corteId)))) {
            Sheet banco = excel.getSheet("Estado de cuenta");
            List<String> descartados = new ArrayList<>();
            for (int fila = 1; fila < banco.getLastRowNum(); fila++) {
                String observacion = textos(banco.getRow(fila)).get(13);
                if (observacion.equals(
                        "Descartado para la liquidación " + conVarias + ": Son de otra liquidación del liquidador")) {
                    descartados.add(observacion);
                }
            }
            assertThat(descartados).hasSize(2);
        }
    }

    private long diners() {
        return jdbc.queryForObject("SELECT id FROM bancos WHERE codigo = 'diners'", Long.class);
    }

    /** El corte preparado (etapa 1) y su estado de cuenta cargado: el banco va antes que las cuentas por cobrar (AP-293). */
    private Escenario preparadoConEstadoDeCuenta() throws Exception {
        EscenarioDeConciliacion escenarios = escenarios();
        Escenario escenario = escenarios.preparar(salida);
        escenarios.prepararElCorte(escenario);
        escenarios.cargarEstadoDeCuenta(escenario);
        return escenario;
    }

    /** Las liquidaciones del escenario en el orden del estado de cuenta sintético: el de los vales. */
    private List<String> liquidaciones(Escenario escenario) {
        return List.copyOf(
                GeneradorDeSinteticos.valorDepositadoPorLiquidacion(escenario.fechaCorte(), escenario.semilla())
                        .keySet());
    }

    private static String esperado(Escenario escenario, String liquidacion) {
        BigDecimal valor = GeneradorDeSinteticos.valorDepositadoPorLiquidacion(
                        escenario.fechaCorte(), escenario.semilla())
                .get(liquidacion);
        return valor.setScale(2, RoundingMode.UNNECESSARY).toPlainString();
    }

    /** La suma del valor a pagar de los vales de una liquidación del corte, sin rechazados, leída de la base. */
    private BigDecimal valorAPagar(long corteId, String numeroLiquidacion) {
        return jdbc.queryForObject(
                "SELECT sum(t.valor_neto) FROM transacciones_canonicas t JOIN liquidaciones l ON l.id = t.liquidacion_id"
                        + " WHERE l.corte_id = ? AND l.numero_liquidacion = ? AND NOT t.es_rechazo",
                BigDecimal.class,
                corteId,
                numeroLiquidacion);
    }

    private String vista(long corteId) throws Exception {
        return mvc.perform(get("/api/v1/cortes/" + corteId + "/estado-cuenta")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
    }

    private int valesSinRechazo(long corteId, String numeroLiquidacion) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM transacciones_canonicas t JOIN liquidaciones l ON l.id = t.liquidacion_id"
                        + " WHERE l.corte_id = ? AND l.numero_liquidacion = ? AND NOT t.es_rechazo"
                        + " AND t.estado <> 'ANULADA'",
                Integer.class,
                corteId,
                numeroLiquidacion);
    }

    /** Los vales del corte sin los anulados: los rechazados o los demás. */
    private int vales(long corteId, boolean rechazados) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM transacciones_canonicas WHERE corte_id = ? AND es_rechazo = ?"
                        + " AND estado <> 'ANULADA'",
                Integer.class,
                corteId,
                rechazados);
    }

    private static BigDecimal importe(Object texto) {
        return new BigDecimal((String) texto);
    }

    /** El número de la celda, exacto al centavo: falla si Excel no guarda exactamente un importe de dos decimales. */
    private static BigDecimal numero(Cell celda) {
        assertThat(celda.getCellType()).isEqualTo(CellType.NUMERIC);
        return BigDecimal.valueOf(celda.getNumericCellValue()).setScale(2, RoundingMode.UNNECESSARY);
    }

    private static List<String> textos(Row fila) {
        DataFormatter formato = new DataFormatter();
        List<String> textos = new ArrayList<>();
        for (int columna = 0; columna < fila.getLastCellNum(); columna++) {
            textos.add(formato.formatCellValue(fila.getCell(columna)));
        }
        return textos;
    }

    private static String libro(long corte) {
        return "/api/v1/cortes/" + corte + "/libro-de-cuadre.xlsx";
    }

    private static Map<String, Object> linea(String vista, String numeroLiquidacion) {
        List<Map<String, Object>> lineas =
                JsonPath.read(vista, "$.liquidaciones[?(@.numeroLiquidacion == '" + numeroLiquidacion + "')]");
        assertThat(lineas).hasSize(1);
        return lineas.getFirst();
    }

    /** El cruce propuesto con esa diferencia: el escenario tiene uno del mismo monto y otro con un centavo más. */
    private long propuesto(Escenario escenario, String diferencia) throws Exception {
        String vista = mvc.perform(get("/api/v1/cortes/" + escenario.corteId() + "/estado-cuenta")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andReturn()
                .getResponse()
                .getContentAsString();
        List<Number> ids = JsonPath.read(
                vista,
                "$.liquidaciones[?(@.resultado == 'PROPUESTA' && @.diferencia == '" + diferencia
                        + "')].cruceBancarioId");
        assertThat(ids).hasSize(1);
        return ids.getFirst().longValue();
    }

    private RequestBuilder cruzar(long corteId, String rol) {
        return post("/api/v1/cortes/" + corteId + "/estado-cuenta/cruzar")
                .with(UsuariosDePrueba.sesion(usuarios, rol))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}");
    }

    private RequestBuilder tratar(long cruce, String accion, String cuerpo, String rol) {
        return post("/api/v1/cruces-bancarios/" + cruce + "/" + accion)
                .with(UsuariosDePrueba.sesion(usuarios, rol))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(cuerpo);
    }

    private static long liquidacionId(String vista, String numeroLiquidacion) {
        return ((Number) linea(vista, numeroLiquidacion).get("liquidacionId")).longValue();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> creditos(String vista, String numeroLiquidacion) {
        return (Map<String, Object>) linea(vista, numeroLiquidacion).get("creditos");
    }

    /** El crédito posible de una liquidación con varias acreditaciones, por su documento (AP-296). */
    private static long partida(String vista, String numeroLiquidacion, String documento) {
        List<Number> ids = JsonPath.read(
                vista,
                "$.liquidaciones[?(@.numeroLiquidacion == '" + numeroLiquidacion + "')].creditos.movimientos[?(@"
                        + ".documento == '" + documento + "')].partidaId");
        assertThat(ids).hasSize(1);
        return ids.getFirst().longValue();
    }

    private RequestBuilder decidir(long liquidacion, String cuerpo, String rol) {
        return post("/api/v1/liquidaciones/" + liquidacion + "/decidir-acreditacion")
                .with(UsuariosDePrueba.sesion(usuarios, rol))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(cuerpo);
    }
}
