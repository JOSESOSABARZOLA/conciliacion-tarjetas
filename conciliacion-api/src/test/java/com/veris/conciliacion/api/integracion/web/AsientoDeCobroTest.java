package com.veris.conciliacion.api.integracion.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.veris.conciliacion.api.integracion.BaseDeDatosDePrueba;
import com.veris.conciliacion.api.integracion.ConfiguracionDePrueba;
import com.veris.conciliacion.api.integracion.corrida.EscenarioDeConciliacion;
import com.veris.conciliacion.api.integracion.corrida.EscenarioDeConciliacion.Escenario;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaService;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaService;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioService;
import com.veris.conciliacion.core.puertos.Reloj;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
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

/** El asiento de cobro del corte, con el estado de cuenta cruzado y confirmado por la API (OPA-092; AP-494). */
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
@DisplayName("Asiento de cobro del corte (SCR-006; HU-052)")
class AsientoDeCobroTest {

    private static final String ANALISTA = "ANALISTA";
    private static final String CONTABILIDAD = "Contabilidad";
    private static final String PAGADOS =
            " FROM transacciones_canonicas t JOIN liquidaciones l ON l.id = t.liquidacion_id"
                    + " WHERE t.corte_id = ? AND l.estado = 'CONCILIADA_BANCO' AND t.estado <> 'ANULADA'";
    private static final int DEBITO = 6;
    private static final int CREDITO = 7;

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
    private Reloj reloj;

    @TempDir
    private Path salida;

    @Test
    @DisplayName(
            "CP-052-01-22 El asiento lleva una línea por pago confirmado con su monto y su documento, la comisión del"
                    + " libro de cuadre, los conciliados y, en Err, solo los pagados sin conciliar; con pagos exactos, la"
                    + " diferencia es la de las retenciones (AP-494, AP-495)")
    void asiento() throws Exception {
        Escenario escenario = conciliado(true);
        long corte = escenario.corteId();

        byte[] libro = descargar(corte);

        try (XSSFWorkbook excel = new XSSFWorkbook(new ByteArrayInputStream(libro))) {
            Sheet hoja = excel.getSheet("Asiento de cobro");
            assertThat(textos(hoja.getRow(0)))
                    .containsExactly(
                            "TEXTO DE LA TRANSACCIÓN",
                            "FECHA",
                            "TIPO DE CUENTA",
                            "CUENTA",
                            "TIPO DE CUENTA",
                            "Cuenta de contrapartida",
                            "DÉBITO",
                            "CRÉDITO",
                            "DEPARTAMENTO",
                            "",
                            "",
                            "TIPO DE TRANSACCIÓN BANCARIA",
                            "referencia de pago ",
                            "PERFIL DE ASIENTO CONTABLE");
            assertThat(hoja.isColumnHidden(5)).isTrue();

            List<Map<String, Object>> pagos = jdbc.queryForList(
                    "SELECT m.referencia_bancaria, m.valor FROM partidas_estado_cuenta m WHERE m.estado_conciliacion ="
                            + " 'CONCILIADA' AND m.id IN (SELECT p.partida_estado_cuenta_id FROM cruce_bancario_partidas p"
                            + " JOIN cruce_bancario_liquidaciones c ON c.cruce_bancario_id = p.cruce_bancario_id"
                            + " JOIN liquidaciones l ON l.id = c.liquidacion_id WHERE l.corte_id = ?) ORDER BY m.fecha, m.id",
                    corte);
            assertThat(pagos).hasSize(2);
            String texto = "COBRO TC DINERS - VISA MASTERCARD DIS AL "
                    + jdbc.queryForObject(
                                    "SELECT max(t.fecha_transaccion)" + PAGADOS + " AND NOT t.es_rechazo",
                                    LocalDate.class,
                                    corte)
                            .format(DateTimeFormatter.ofPattern("dd-MM-yyyy"));
            for (int n = 0; n < pagos.size(); n++) {
                Row fila = hoja.getRow(n + 1);
                assertThat(textos(fila))
                        .containsExactly(
                                texto,
                                "#",
                                "BANCO",
                                "PICHINCHA",
                                CONTABILIDAD,
                                "",
                                "#",
                                "",
                                "PMQ01",
                                "",
                                "",
                                "N/CR_TC",
                                (String) pagos.get(n).get("referencia_bancaria"),
                                "");
                assertThat(importe(fila, DEBITO))
                        .isEqualByComparingTo((BigDecimal) pagos.get(n).get("valor"));
                assertThat(DateUtil.isCellDateFormatted(fila.getCell(1))).isTrue();
                assertThat(fila.getCell(1).getLocalDateTimeCellValue().toLocalDate())
                        .as("el día en que se genera")
                        .isEqualTo(reloj.ahora().atZone(Reloj.ZONA_NEGOCIO).toLocalDate());
            }
            List<String> delLibro = losQueCruzanEnElLibro(corte);
            assertThat(delLibro.subList(0, delLibro.size() - 1))
                    .as("los créditos con «¿Cruza?» = Sí del libro de cuadre, en su orden")
                    .containsExactlyElementsOf(List.of(1, 2).stream()
                            .map(hoja::getRow)
                            .map(fila -> fila.getCell(12).getStringCellValue() + " " + importe(fila, DEBITO))
                            .toList());
            Row comision = hoja.getRow(3);
            assertThat(textos(comision))
                    .containsExactly(
                            texto,
                            "#",
                            CONTABILIDAD,
                            "52020112",
                            CONTABILIDAD,
                            "",
                            "#",
                            "",
                            "VD027",
                            "0000",
                            "000",
                            "",
                            "",
                            "");
            assertThat(importe(comision, DEBITO))
                    .as("la misma del libro de cuadre")
                    .isPositive()
                    .isEqualByComparingTo(calculos(corte, "'COMISION'"))
                    .isEqualByComparingTo(new BigDecimal(delLibro.getLast()));
            Row conciliados = hoja.getRow(4);
            assertThat(textos(conciliados))
                    .containsExactly(
                            texto,
                            "#",
                            CONTABILIDAD,
                            "11010220",
                            CONTABILIDAD,
                            "",
                            "",
                            "#",
                            "PMQ01",
                            "",
                            "",
                            "",
                            "",
                            "");
            assertThat(importe(conciliados, CREDITO)).isEqualByComparingTo(suma(corte, " AND t.estado = 'CONCILIADA'"));
            Row sinConciliar = hoja.getRow(5);
            assertThat(textos(sinConciliar).getFirst()).isEqualTo(texto.replace(" DIS ", " DISC ") + " Err");
            assertThat(textos(sinConciliar).get(3)).isEqualTo("11010220");
            assertThat(importe(sinConciliar, CREDITO))
                    .as("sin los que rechazó el liquidador")
                    .isPositive()
                    .isEqualByComparingTo(suma(corte, " AND t.estado <> 'CONCILIADA' AND NOT t.es_rechazo"));
            assertThat(textos(hoja.getRow(6)))
                    .containsExactly(
                            texto,
                            "#",
                            CONTABILIDAD,
                            "11021004",
                            CONTABILIDAD,
                            "",
                            "",
                            "",
                            "PMQ01",
                            "",
                            "",
                            "",
                            "",
                            "");
            BigDecimal retenciones = calculos(corte, "'IVA','RENTA'");
            assertThat(retenciones).as("el corte sintético las trae").isPositive();
            assertThat(importe(hoja.getRow(7), CREDITO).subtract(importe(hoja.getRow(7), DEBITO)))
                    .isEqualByComparingTo(retenciones);
            assertThat(importe(hoja.getRow(8), CREDITO)).isEqualByComparingTo(retenciones.negate());
            assertThat(textos(hoja.getRow(8)).getFirst()).isEqualTo("NO CUADRA");
            assertThat(hoja.getLastRowNum()).isEqualTo(8);
            assertThat(control(excel)).startsWith("NO CUADRA.");
        }
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM auditoria WHERE accion = 'EXPORTABLE_DESCARGADO' AND registro_id = ? AND"
                                + " contexto->>'reporte' LIKE 'Asiento_Cobro_%' AND contexto->>'controles' = 'no cuadran'",
                        Integer.class, corte))
                .isOne();
    }

    @Test
    @DisplayName(
            "CP-052-01-23 Si el débito y el crédito suman lo mismo, el asiento no lleva el aviso y el resumen dice que"
                    + " cuadra; con un pago aceptado con un centavo de más, ese centavo entra en la diferencia (AP-494)")
    void cuadra() throws Exception {
        long exacto = conciliado(true).corteId();
        // Como un corte sin retenciones: su valor pasa a la comisión de un vale pagado
        jdbc.update(
                "UPDATE calculos SET valor = valor + ? WHERE id = (SELECT min(c.id) FROM calculos c WHERE c.vigente AND"
                        + " c.concepto = 'COMISION' AND c.transaccion_id IN (SELECT t.id" + PAGADOS
                        + " AND NOT t.es_rechazo))",
                calculos(exacto, "'IVA','RENTA'"),
                exacto);
        try (XSSFWorkbook excel = new XSSFWorkbook(new ByteArrayInputStream(descargar(exacto)))) {
            Row diferencia = excel.getSheet("Asiento de cobro").getRow(8);
            assertThat(diferencia.getCell(0)).isNull();
            assertThat(importe(diferencia, CREDITO)).isZero();
            assertThat(control(excel)).startsWith("Cuadra.");
        }

        long conUnCentavo = conciliado(false).corteId();
        try (XSSFWorkbook excel = new XSSFWorkbook(new ByteArrayInputStream(descargar(conUnCentavo)))) {
            assertThat(importe(excel.getSheet("Asiento de cobro").getRow(8), CREDITO))
                    .isEqualByComparingTo(new BigDecimal("0.01").subtract(calculos(conUnCentavo, "'IVA','RENTA'")));
            assertThat(control(excel)).startsWith("NO CUADRA.");
        }
    }

    @Test
    @DisplayName(
            "CP-052-01-24 Sin conciliar o sin pagos confirmados no hay asiento, quien solo consulta no lo descarga y"
                    + " un corte que no existe no se encuentra (AP-494)")
    void cuandoNoSeDescarga() throws Exception {
        EscenarioDeConciliacion escenarios = escenarios();
        Escenario escenario = escenarios.preparar(salida);
        escenarios.prepararElCorte(escenario);

        mvc.perform(get(ruta(escenario.corteId())).with(UsuariosDePrueba.sesion(usuarios, ANALISTA)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("TRANSICION_INVALIDA"));
        mvc.perform(get(ruta(escenario.corteId())).with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isForbidden());
        mvc.perform(get(ruta(999_999_999)).with(UsuariosDePrueba.sesion(usuarios, ANALISTA)))
                .andExpect(status().isNotFound());

        // Da por pagadas las liquidaciones sin ningún cruce con el estado de cuenta
        escenarios.conciliar(escenario);
        mvc.perform(get(ruta(escenario.corteId())).with(UsuariosDePrueba.sesion(usuarios, ANALISTA)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("BANCO_PENDIENTE"));
    }

    /** Un corte con dos liquidaciones pagadas y confirmadas, conciliado con las cuentas por cobrar. */
    private Escenario conciliado(boolean exactos) throws Exception {
        EscenarioDeConciliacion escenarios = escenarios();
        Escenario escenario = escenarios.preparar(salida);
        escenarios.prepararElCorte(escenario);
        if (exactos) {
            escenarios.cargarEstadoDeCuentaSinDiferencia(escenario);
        } else {
            escenarios.cargarEstadoDeCuenta(escenario);
        }
        enviar("/api/v1/cortes/" + escenario.corteId() + "/estado-cuenta/cruzar", "{}");
        List<Long> cruces = jdbc.queryForList(
                "SELECT c.id FROM cruces_bancarios c JOIN cruce_bancario_liquidaciones q ON q.cruce_bancario_id = c.id"
                        + " JOIN liquidaciones l ON l.id = q.liquidacion_id WHERE l.corte_id = ? AND c.estado ="
                        + " 'PROPUESTO' ORDER BY c.id",
                Long.class,
                escenario.corteId());
        assertThat(cruces).hasSize(2);
        for (long cruce : cruces) {
            enviar("/api/v1/cruces-bancarios/" + cruce + "/confirmar", "{\"justificacion\":\"Prueba sintética\"}");
        }
        long corrida = escenarios.conciliarConLasCuentasPorCobrar(escenario.corteId());
        assertThat(escenarios.estado(corrida)).isEqualTo("COMPLETADA");
        return escenario;
    }

    private void enviar(String ruta, String cuerpo) throws Exception {
        mvc.perform(post(ruta)
                        .with(UsuariosDePrueba.sesion(usuarios, ANALISTA))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cuerpo))
                .andExpect(status().isOk());
    }

    private byte[] descargar(long corte) throws Exception {
        MvcResult iniciada = mvc.perform(get(ruta(corte)).with(UsuariosDePrueba.sesion(usuarios, ANALISTA)))
                .andExpect(request().asyncStarted())
                .andReturn();
        MvcResult terminada =
                mvc.perform(asyncDispatch(iniciada)).andExpect(status().isOk()).andReturn();
        assertThat(terminada.getResponse().getHeader(HttpHeaders.CONTENT_DISPOSITION))
                .contains("Asiento_Cobro_"
                        + jdbc.queryForObject("SELECT max(id) FROM corridas WHERE corte_id = ?", Long.class, corte)
                        + ".xlsx");
        return terminada.getResponse().getContentAsByteArray();
    }

    /** Lo que suman esos conceptos de los vales que pagó el banco. */
    private BigDecimal calculos(long corte, String conceptos) {
        return jdbc.queryForObject(
                "SELECT sum(c.valor) FROM calculos c WHERE c.vigente AND c.concepto IN (" + conceptos
                        + ") AND c.transaccion_id IN (SELECT t.id" + PAGADOS + " AND NOT t.es_rechazo)",
                BigDecimal.class,
                corte);
    }

    /** De la hoja del estado de cuenta: documento y monto de cada crédito que cruza y, al final, la suma de EUT8VL. */
    private List<String> losQueCruzanEnElLibro(long corte) throws Exception {
        MvcResult iniciada = mvc.perform(get("/api/v1/cortes/" + corte + "/libro-de-cuadre.xlsx")
                        .with(UsuariosDePrueba.sesion(usuarios, ANALISTA)))
                .andExpect(request().asyncStarted())
                .andReturn();
        byte[] libro =
                mvc.perform(asyncDispatch(iniciada)).andReturn().getResponse().getContentAsByteArray();
        List<String> cruzan = new ArrayList<>();
        try (XSSFWorkbook excel = new XSSFWorkbook(new ByteArrayInputStream(libro))) {
            Sheet hoja = excel.getSheet("Estado de cuenta");
            assertThat(hoja.getRow(0).getCell(9).getStringCellValue()).isEqualTo("Suma de EUT8VL");
            for (int n = 1; n < hoja.getLastRowNum(); n++) {
                Row fila = hoja.getRow(n);
                if (fila.getCell(6).getStringCellValue().equals("Sí")) {
                    cruzan.add(fila.getCell(3).getStringCellValue() + " " + importe(fila, 4));
                }
            }
            cruzan.add(importe(hoja.getRow(hoja.getLastRowNum()), 9).toPlainString());
        }
        return cruzan;
    }

    private BigDecimal suma(long corte, String condicion) {
        return jdbc.queryForObject(
                "SELECT coalesce(sum(t.valor_bruto), 0)" + PAGADOS + condicion, BigDecimal.class, corte);
    }

    private static BigDecimal importe(Row fila, int columna) {
        return BigDecimal.valueOf(fila.getCell(columna).getNumericCellValue());
    }

    /** Las 14 celdas; una con un número es {@code #} y una vacía, un texto vacío. */
    private static List<String> textos(Row fila) {
        List<String> textos = new ArrayList<>();
        for (int n = 0; n < 14; n++) {
            Cell celda = fila.getCell(n);
            if (celda == null || celda.getCellType() == CellType.BLANK) {
                textos.add("");
            } else {
                textos.add(celda.getCellType() == CellType.NUMERIC ? "#" : celda.getStringCellValue());
            }
        }
        return textos;
    }

    private static String control(XSSFWorkbook excel) {
        Sheet resumen = excel.getSheet("Resumen");
        return resumen.getRow(resumen.getLastRowNum()).getCell(3).getStringCellValue();
    }

    private EscenarioDeConciliacion escenarios() {
        return new EscenarioDeConciliacion(ingesta, corridas, usuariosConsulta, jdbc);
    }

    private static String ruta(long corte) {
        return "/api/v1/cortes/" + corte + "/asiento-cobro.xlsx";
    }
}
