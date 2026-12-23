package com.veris.conciliacion.api.integracion.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.RequestBuilder;

/**
 * La plantilla de apoyo de un corte (OPA-090; AP-403), de punta a punta sobre PostgreSQL 18.7 real. Datos sintéticos.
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
// Sin el volcado de MockMvc: lo escribe tras cada petición recorriendo las cabeceras, y en una descarga
// (StreamingResponseBody) el hilo que escribe el archivo aún las completa: ConcurrentModificationException (AP-524)
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@DisplayName("Plantilla de apoyo del corte (SCR-011; HU-041)")
class PlantillaTest {

    private static final String ANALISTA = "ANALISTA";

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
    @DisplayName("CP-041-01-33 La plantilla lleva los títulos del archivo de la analista y un vale por fila de las"
            + " liquidaciones que el banco pagó, con las fuentes que indica su primera fila")
    void losValesPagados() throws Exception {
        EscenarioDeConciliacion escenarios = escenarios();
        Escenario escenario = escenarios.preparar(salida);
        long corte = escenario.corteId();
        escenarios.prepararElCorte(escenario);
        escenarios.cargarEstadoDeCuenta(escenario);
        confirmarLoQueAcreditoElBanco(corte);
        List<Map<String, Object>> esperados = jdbc.queryForList(
                "SELECT t.raw->>'EUNREC' AS lote, t.raw->>'EUNUVA' AS vale, t.marca, t.raw->>'EUEJNR' AS liquidacion,"
                        + " t.raw->>'EUOENU' AS fecha, to_char(p.fecha, 'YYYYMMDD') AS pago,"
                        + " t.raw->>'EUJ6NB' AS autorizacion, t.raw->>'EUT8VL' AS comision,"
                        + " t.raw->>'EUT9VL' AS neto, t.raw->>'EUUAVL' AS iva, t.raw->>'EURETE' AS renta"
                        + " FROM transacciones_canonicas t"
                        + " JOIN cruce_bancario_liquidaciones l ON l.liquidacion_id = t.liquidacion_id"
                        + " JOIN cruces_bancarios c ON c.id = l.cruce_bancario_id AND c.estado = 'CONFIRMADO'"
                        + " JOIN cruce_bancario_partidas m ON m.cruce_bancario_id = c.id"
                        + " JOIN partidas_estado_cuenta p ON p.id = m.partida_estado_cuenta_id"
                        + " WHERE t.corte_id = ? AND NOT t.es_rechazo ORDER BY t.archivo_id, t.nro_linea",
                corte);
        assertThat(esperados).isNotEmpty().hasSizeLessThan(contar("""
                SELECT count(*) FROM transacciones_canonicas WHERE corte_id = ? AND NOT es_rechazo""", corte));

        try (XSSFWorkbook excel = new XSSFWorkbook(new ByteArrayInputStream(descargar(corte)))) {
            assertThat(excel.getNumberOfSheets()).isOne();
            XSSFSheet hoja = excel.getSheet("Plantilla");
            assertThat(textos(hoja.getRow(0)))
                    .containsExactly(
                            "EUNREC",
                            "EUNUVA",
                            "Marca",
                            "total vale",
                            "EUEJNR",
                            "EUOENU",
                            "",
                            "EUJ6NB",
                            "banco",
                            "EUT8VL",
                            "EUUAVL",
                            "EURETE",
                            "");
            assertThat(textos(hoja.getRow(1)))
                    .containsExactly(
                            "RECAP",
                            "VALE",
                            "TARJETA",
                            "CONSUMO ",
                            "LIQUIDACION",
                            "FECHA DE VALE",
                            "FECHA DE PAGO",
                            "COMISION",
                            "NETO A PAGAR ",
                            "COMISION ",
                            "RTE IVA",
                            "RTE FTE ",
                            "VALOR TOTAL");
            assertThat(hoja.getCTWorksheet().getAutoFilter().getRef()).isEqualTo("A2:M" + (esperados.size() + 2));
            assertThat(hoja.getLastRowNum()).isEqualTo(esperados.size() + 1);
            for (int n = 0; n < esperados.size(); n++) {
                Map<String, Object> vale = esperados.get(n);
                Row fila = hoja.getRow(n + 2);
                BigDecimal total = importe(vale, "comision").add(importe(vale, "neto"));
                assertThat(numero(fila, 0)).isEqualByComparingTo(importe(vale, "lote"));
                assertThat(numero(fila, 1)).isEqualByComparingTo(importe(vale, "vale"));
                assertThat(fila.getCell(2).getStringCellValue()).isEqualTo(vale.get("marca"));
                assertThat(numero(fila, 3)).isEqualByComparingTo(total);
                assertThat(fila.getCell(4).getStringCellValue()).hasSize(5).isEqualTo(ultimosCinco((String)
                        vale.get("liquidacion")));
                assertThat(numero(fila, 5)).isEqualByComparingTo(importe(vale, "fecha"));
                assertThat(numero(fila, 6))
                        .as("la fecha de pago del estado de cuenta")
                        .isEqualByComparingTo(importe(vale, "pago"));
                assertThat(new DataFormatter().formatCellValue(fila.getCell(7)))
                        .as("la autorización, bajo el título «COMISION»")
                        .isEqualTo(sinCeros((String) vale.get("autorizacion")));
                assertThat(numero(fila, 8))
                        .isEqualByComparingTo(importe(vale, "neto")
                                .subtract(importe(vale, "iva"))
                                .subtract(importe(vale, "renta")));
                assertThat(numero(fila, 9)).isEqualByComparingTo(importe(vale, "comision"));
                assertThat(numero(fila, 10)).isEqualByComparingTo(importe(vale, "iva"));
                assertThat(numero(fila, 11)).isEqualByComparingTo(importe(vale, "renta"));
                assertThat(numero(fila, 12)).isEqualByComparingTo(total);
                assertThat(fila.getCell(3).getCellStyle().getDataFormatString())
                        .as("sin separador de miles")
                        .isEqualTo("General");
            }
        }
        assertThat(contar(
                        "SELECT count(*) FROM auditoria WHERE accion = 'EXPORTABLE_DESCARGADO' AND tabla = 'cortes'"
                                + " AND registro_id = ? AND contexto->>'reporte' = 'plantilla'"
                                + " AND contexto->>'filas' = ?",
                        corte,
                        String.valueOf(esperados.size())))
                .isOne();
    }

    @Test
    @DisplayName("CP-041-01-34 Un vale pagado que no cumple las fórmulas va en la plantilla con sus importes; los"
            + " rechazados por el liquidador y los anulados, no")
    void conElQueNoCumpleLasFormulas() throws Exception {
        EscenarioDeConciliacion escenarios = escenarios();
        Escenario escenario = escenarios.prepararConUnValeQueNoCumpleLasFormulas(salida);
        long corte = escenario.corteId();
        escenarios.prepararElCorte(escenario);
        escenarios.darPorPagadas(corte);
        int validos =
                contar("SELECT count(*) FROM transacciones_canonicas WHERE corte_id = ? AND NOT es_rechazo", corte);
        assertThat(contar("SELECT count(*) FROM transacciones_canonicas WHERE corte_id = ? AND es_rechazo", corte))
                .isPositive();
        String incumple = sinCeros(
                GeneradorDeSinteticos.voucherQueNoCumpleLasFormulas(escenario.fechaCorte(), escenario.semilla()));
        jdbc.update(
                "UPDATE transacciones_canonicas SET estado = 'ANULADA' WHERE id = (SELECT max(id) FROM"
                        + " transacciones_canonicas WHERE corte_id = ? AND NOT es_rechazo AND ltrim(voucher, '0') <> ?)",
                corte,
                incumple);

        try (XSSFWorkbook excel = new XSSFWorkbook(new ByteArrayInputStream(descargar(corte)))) {
            XSSFSheet hoja = excel.getSheet("Plantilla");
            assertThat(hoja.getLastRowNum() - 1).isEqualTo(validos - 1);
            List<Row> suyas = new ArrayList<>();
            for (int n = 2; n <= hoja.getLastRowNum(); n++) {
                assertThat(textos(hoja.getRow(n)))
                        .as("ninguna celda vacía")
                        .hasSize(13)
                        .doesNotContain("");
                if (textos(hoja.getRow(n)).get(1).equals(incumple)) {
                    suyas.add(hoja.getRow(n));
                }
            }
            assertThat(suyas).hasSize(1);
            assertThat(suyas.getFirst().getCell(8).getCellType()).isEqualTo(CellType.NUMERIC);
        }
    }

    @Test
    @DisplayName("CP-041-01-35 Sin preparar el corte, sin decidir el banco o sin nada pagado no hay plantilla, y quien"
            + " solo consulta no la descarga")
    void cuandoNoSeDescarga() throws Exception {
        EscenarioDeConciliacion escenarios = escenarios();
        Escenario escenario = escenarios.preparar(salida);
        long corte = escenario.corteId();
        noSeDescarga(corte, "TRANSICION_INVALIDA");

        escenarios.prepararElCorte(escenario);
        escenarios.cargarEstadoDeCuenta(escenario);
        noSeDescarga(corte, "BANCO_PENDIENTE");
        mvc.perform(get(ruta(corte)).with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isForbidden());
        mvc.perform(get(ruta(999_999_999)).with(UsuariosDePrueba.sesion(usuarios, ANALISTA)))
                .andExpect(status().isNotFound());

        escenarios.darPorPagadas(corte);
        jdbc.update("UPDATE transacciones_canonicas SET estado = 'ANULADA' WHERE corte_id = ?", corte);
        noSeDescarga(corte, "BANCO_PENDIENTE");
    }

    private void noSeDescarga(long corte, String codigo) throws Exception {
        mvc.perform(get(ruta(corte)).with(UsuariosDePrueba.sesion(usuarios, ANALISTA)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value(codigo));
    }

    /** Cruza el corte con el estado de cuenta y confirma todos los cruces propuestos; el resto queda sin acreditación. */
    private void confirmarLoQueAcreditoElBanco(long corte) throws Exception {
        mvc.perform(conCuerpo("/api/v1/cortes/" + corte + "/estado-cuenta/cruzar", "{}"))
                .andExpect(status().isOk());
        String vista = mvc.perform(get("/api/v1/cortes/" + corte + "/estado-cuenta")
                        .with(UsuariosDePrueba.sesion(usuarios, ANALISTA)))
                .andReturn()
                .getResponse()
                .getContentAsString();
        List<Number> propuestos =
                JsonPath.read(vista, "$.liquidaciones[?(@.resultado == 'PROPUESTA')].cruceBancarioId");
        assertThat(propuestos).isNotEmpty();
        for (Number cruce : propuestos) {
            mvc.perform(conCuerpo(
                            "/api/v1/cruces-bancarios/" + cruce + "/confirmar",
                            "{\"justificacion\":\"Revisado con el estado de cuenta\"}"))
                    .andExpect(status().isOk());
        }
    }

    private RequestBuilder conCuerpo(String ruta, String cuerpo) {
        return post(ruta)
                .with(UsuariosDePrueba.sesion(usuarios, ANALISTA))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(cuerpo);
    }

    private byte[] descargar(long corte) throws Exception {
        MvcResult iniciada = mvc.perform(get(ruta(corte)).with(UsuariosDePrueba.sesion(usuarios, ANALISTA)))
                .andExpect(request().asyncStarted())
                .andReturn();
        MvcResult terminada =
                mvc.perform(asyncDispatch(iniciada)).andExpect(status().isOk()).andReturn();
        assertThat(terminada.getResponse().getHeader(HttpHeaders.CONTENT_DISPOSITION))
                .contains("plantilla-diners-");
        return terminada.getResponse().getContentAsByteArray();
    }

    private static List<String> textos(Row fila) {
        DataFormatter formato = new DataFormatter();
        List<String> textos = new ArrayList<>();
        for (int c = 0; c < 13; c++) {
            textos.add(formato.formatCellValue(fila.getCell(c)));
        }
        return textos;
    }

    private static BigDecimal numero(Row fila, int columna) {
        return BigDecimal.valueOf(fila.getCell(columna).getNumericCellValue());
    }

    private static BigDecimal importe(Map<String, Object> vale, String dato) {
        return new BigDecimal(((String) vale.get(dato)).strip());
    }

    private static String ultimosCinco(String liquidacion) {
        return liquidacion.substring(liquidacion.length() - 5);
    }

    private static String sinCeros(String texto) {
        return texto.strip().replaceFirst("^0+(?=.)", "");
    }

    private int contar(String sql, Object... parametros) {
        return jdbc.queryForObject(sql, Integer.class, parametros);
    }

    private EscenarioDeConciliacion escenarios() {
        return new EscenarioDeConciliacion(ingesta, corridas, usuariosConsulta, jdbc);
    }

    private static String ruta(long corte) {
        return "/api/v1/cortes/" + corte + "/plantilla.xlsx";
    }
}
