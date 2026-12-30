package com.veris.conciliacion.api.integracion.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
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

/**
 * Los archivos con lo que no se concilió (OPA-088, OPA-089; AP-401) y con lo que sí (OPA-091; AP-492), de punta a punta
 * sobre PostgreSQL 18.7 real. Datos sintéticos, también los textos y las personas.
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
@DisplayName("Rechazados del banco y pendientes de AX (SCR-006; HU-052)")
class ArchivosDeRechazadosTest {

    private static final String ANALISTA = "ANALISTA";
    private static final String BANCO = "rechazados-banco";
    private static final String AX = "pendientes-ax";
    private static final String PROCESADOS = "procesados-ax";
    private static final String CAUSA = "causaRechazo";
    private static final String NOVEDAD = "novedadesConciliacion";
    private static final String TEXTO = "TEXTO SINTETICO ";
    private static final Path PACKS = Path.of(ConfiguracionDePrueba.RUTA_PACKS);
    private static final List<String> COLUMNAS_DEL_BANCO = List.of(
            "recap",
            "vale",
            "tarjeta",
            "valorConsumo",
            "compPago2",
            "fechaVale",
            "fechaPago",
            "fechaValeAjustada",
            "fechaPagoAjustada",
            "comision",
            "neto",
            "comision2",
            "retIva",
            "retFte",
            "total",
            NOVEDAD,
            "estadoConciliacion",
            CAUSA,
            "asientoAxRelacionado",
            "valorAxRelacionado",
            "diferenciaValor",
            "diferenciaDias");
    private static final List<String> COLUMNAS_DE_AX = List.of(
            "notaCredito",
            "numeroLote",
            "numeroVoucher",
            "asiento",
            "perfilAsientoContable",
            "monedaImporte",
            "fechaVencimiento",
            "departamento",
            "textoTransicion",
            "importeLiquidar",
            "textoTransaccion2",
            "formaPago",
            "cuenta",
            "aprobadoPor",
            "fecha",
            NOVEDAD,
            "estadoConciliacion",
            CAUSA,
            "valeBancoRelacionado",
            "diasAntiguedad");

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

    /** Un vale sin cuenta por cobrar en el reporte sintético. */
    private record ValeSinCuenta(String lote, String voucher, BigDecimal valor, LocalDate fecha) {}

    @Test
    @DisplayName("CP-052-01-12 Los rechazados del banco llevan las columnas de la analista, cada vale con su causa y lo"
            + " parecido de AX, con números y fechas de Excel, y el resumen cuadra")
    void rechazadosDelBanco() throws Exception {
        Escenario escenario = conCausasDistintas();
        long corrida = ultimaCorrida(escenario);

        byte[] libro = descargar(escenario, BANCO, "Rechazados_Banco_" + corrida + ".xlsx");
        Map<String, List<Map<String, String>>> porCausa = porCausa(filas(libro));

        assertThat(encabezados(libro)).isEqualTo(COLUMNAS_DEL_BANCO);
        assertThat(porCausa.keySet())
                .containsExactlyInAnyOrder(
                        "VALOR_DISTINTO", "RECHAZO_LIQUIDADOR", "AMBIGUO", "SOLO_FECHA", "VALE_DISTINTO");
        Map<String, String> valor = porCausa.get("VALOR_DISTINTO").getFirst();
        assertThat(valor)
                .containsEntry("estadoConciliacion", "ERR")
                .containsEntry("diferenciaValor", "-0.01")
                .containsEntry("diferenciaDias", "0")
                .containsEntry("total", valor.get("valorConsumo"));
        assertThat(valor.get("asientoAxRelacionado")).isNotBlank();
        assertThat(porCausa.get("AMBIGUO").getFirst().get("asientoAxRelacionado"))
                .as("los dos asientos, separados por punto y coma")
                .contains(";");
        assertThat(porCausa.get("SOLO_FECHA").getFirst()).containsEntry("diferenciaDias", "7");
        assertThat(porCausa.get("VALE_DISTINTO").getFirst().get(NOVEDAD)).startsWith("Posible vale mal digitado");
        assertThat(porCausa.get("RECHAZO_LIQUIDADOR").getFirst().get(NOVEDAD)).contains("PRODUCTO ESPECIAL");
        assertThat(filas(libro))
                .extracting(fila -> fila.get(NOVEDAD))
                .as("las explicaciones nombran el ERP, no AX (AP-538)")
                .noneMatch(novedad -> novedad.matches(".*\\bAX\\b.*"))
                .anyMatch(novedad -> novedad.startsWith("El ERP tiene el mismo lote y vale por "));
        try (XSSFWorkbook excel = new XSSFWorkbook(new ByteArrayInputStream(libro))) {
            XSSFSheet hoja = excel.getSheet("Rechazados");
            Row primera = hoja.getRow(1);
            assertThat(celda(primera, "valorConsumo").getCellType()).isEqualTo(CellType.NUMERIC);
            assertThat(celda(primera, "fechaVale").getNumericCellValue()).isGreaterThan(20_000_000);
            assertThat(DateUtil.isCellDateFormatted(celda(primera, "fechaValeAjustada")))
                    .isTrue();
            assertThat(hoja.getPaneInformation().isFreezePane()).isTrue();
            assertThat(hoja.getCTWorksheet().isSetAutoFilter()).isTrue();
            assertThat(hoja.getLastRowNum())
                    .as("una fila por vale, sin total")
                    .isEqualTo(filas(libro).size());
        }
        Map<String, List<String>> resumen = resumen(libro);
        assertThat(resumen.get("Vales rechazados").get(1))
                .isEqualTo(String.valueOf(filas(libro).size()));
        assertThat(resumen.get("SIN_REGISTRO_AX").get(1)).isEqualTo("0");
        assertThat(resumen.get("En espera del banco").get(1)).isEqualTo("0");
        assertThat(resumen.toString()).doesNotContain("de AX");
        assertThat(controles(resumen)).hasSize(3).allMatch(control -> control.startsWith("Cuadra."));
        assertThat(contar(
                        "SELECT count(*) FROM auditoria WHERE accion = 'EXPORTABLE_DESCARGADO' AND tabla = 'cortes'"
                                + " AND registro_id = ? AND contexto->>'corrida_id' = ?",
                        escenario.corteId(),
                        String.valueOf(corrida)))
                .isOne();
    }

    @Test
    @DisplayName("CP-052-01-13 Los pendientes de AX llevan los textos del reporte original y quién aprobó, que no se"
            + " guardan en la base, la causa del vale que les corresponde y sus días de antigüedad")
    void pendientesDeAx() throws Exception {
        Escenario escenario = conCausasDistintas();

        byte[] libro = descargar(escenario, AX, "FuncionesAx_Con_Error_" + ultimaCorrida(escenario) + ".xlsx");
        List<Map<String, String>> filas = filas(libro);
        Map<String, List<Map<String, String>>> porCausa = porCausa(filas);

        assertThat(encabezados(libro)).isEqualTo(COLUMNAS_DE_AX);
        assertThat(filas).allSatisfy(fila -> {
            assertThat(fila).containsEntry("notaCredito", "0").containsEntry("estadoConciliacion", "ERR");
            assertThat(fila.get("textoTransicion")).isEqualTo(TEXTO + "1 " + fila.get("numeroVoucher"));
            assertThat(fila.get("textoTransaccion2")).isEqualTo(TEXTO + "2 " + fila.get("numeroVoucher"));
            assertThat(fila.get("aprobadoPor")).isEqualTo("PERSONA SINTETICA");
            assertThat(fila.get("diasAntiguedad"))
                    .isEqualTo(String.valueOf(LocalDate.parse(fila.get("fechaVencimiento"))
                            .until(escenario.fechaCorte(), ChronoUnit.DAYS)));
        });
        assertThat(porCausa.get("AMBIGUO")).hasSize(2);
        assertThat(porCausa.get("VALE_DISTINTO").getFirst().get("valeBancoRelacionado"))
                .startsWith("lote ");
        assertThat(porCausa.get("SIN_REGISTRO_BANCO"))
                .allSatisfy(fila -> assertThat(fila.get("valeBancoRelacionado")).isEmpty());
        assertThat(controles(resumen(libro))).hasSize(3).allMatch(control -> control.startsWith("Cuadra."));
        try (XSSFWorkbook excel = new XSSFWorkbook(new ByteArrayInputStream(libro))) {
            Row primera = excel.getSheet("Pendientes").getRow(1);
            assertThat(celda(primera, "cuenta").getCellType()).isEqualTo(CellType.STRING);
            assertThat(celda(primera, "asiento").getCellType()).isEqualTo(CellType.STRING);
            assertThat(celda(primera, "importeLiquidar").getCellType()).isEqualTo(CellType.NUMERIC);
            assertThat(DateUtil.isCellDateFormatted(celda(primera, "fechaVencimiento")))
                    .isTrue();
        }
        assertThat(contar(
                        "SELECT count(*) FROM partidas_abiertas_erp WHERE CAST(raw AS text) LIKE '%PERSONA SINTETICA%'"
                                + " OR CAST(raw AS text) LIKE '%" + TEXTO + "%'"))
                .as("los textos con datos personales siguen sin guardarse (AP-188)")
                .isZero();
    }

    @Test
    @DisplayName(
            "CP-052-01-20 Las cuentas por cobrar procesadas llevan las 17 columnas de Funciones AX, en el orden del"
                    + " archivo de AX, con los 5 dígitos de la liquidación, FIN y el vale y la regla de su cruce (AP-492)")
    void procesadosDeAx() throws Exception {
        Escenario escenario = conCausasDistintas();

        byte[] libro = descargar(escenario, PROCESADOS, "FuncionesAx_Procesados_" + ultimaCorrida(escenario) + ".xlsx");
        List<Map<String, String>> filas = filas(libro);

        assertThat(encabezados(libro))
                .as("las 17 del archivo con error, sin las 3 que explican la causa")
                .isEqualTo(COLUMNAS_DE_AX.subList(0, 17));
        List<Map<String, Object>> cruces = jdbc.queryForList(
                "SELECT p.asiento_erp, p.valor, t.lote, t.voucher, l.numero_liquidacion_5d FROM matches m"
                        + " JOIN transacciones_canonicas t ON t.id = m.transaccion_id"
                        + " JOIN partidas_abiertas_erp p ON p.id = m.partida_erp_id"
                        + " JOIN liquidaciones l ON l.id = t.liquidacion_id"
                        + " WHERE t.corte_id = ? AND m.estado = 'CONFIRMADO' ORDER BY p.nro_linea",
                escenario.corteId());
        assertThat(filas).isNotEmpty().hasSameSizeAs(cruces);
        for (int n = 0; n < filas.size(); n++) {
            Map<String, String> fila = filas.get(n);
            Map<String, Object> cruce = cruces.get(n);
            assertThat(fila)
                    .containsEntry("asiento", (String) cruce.get("asiento_erp"))
                    .containsEntry("notaCredito", (String) cruce.get("numero_liquidacion_5d"))
                    .containsEntry("estadoConciliacion", "FIN")
                    .containsEntry("aprobadoPor", "PERSONA SINTETICA")
                    .containsEntry("textoTransicion", TEXTO + "1 " + fila.get("numeroVoucher"))
                    .containsEntry(
                            NOVEDAD,
                            "Cruzada con el vale del banco lote " + cruce.get("lote") + " vale " + cruce.get("voucher")
                                    + ". Regla vale-cxc: igualdad exacta");
            assertThat(new BigDecimal(fila.get("importeLiquidar")))
                    .isEqualByComparingTo((BigDecimal) cruce.get("valor"));
        }
        assertThat(filas(descargar(escenario, AX, "FuncionesAx_Con_Error_")))
                .as("ninguna cuenta está en los dos archivos")
                .extracting(fila -> fila.get("asiento"))
                .doesNotContainAnyElementsOf(
                        filas.stream().map(fila -> fila.get("asiento")).toList());
        Map<String, List<String>> resumen = resumen(libro);
        assertThat(resumen.get("Cuentas por cobrar procesadas").get(1)).isEqualTo(String.valueOf(filas.size()));
        assertThat(resumen.get("Regla vale-cxc: igualdad exacta").get(1)).isEqualTo(String.valueOf(filas.size()));
        assertThat(controles(resumen)).singleElement().asString().startsWith("Cuadra.");
        assertThat(contar(
                        "SELECT count(*) FROM auditoria WHERE accion = 'EXPORTABLE_DESCARGADO' AND registro_id = ?"
                                + " AND contexto->>'reporte' LIKE 'FuncionesAx_Procesados_%'",
                        escenario.corteId()))
                .isOne();
    }

    @Test
    @DisplayName(
            "CP-052-01-21 Una cuenta por cobrar cuyo cruce propuesto confirma una persona sale entre las procesadas y"
                    + " lo dice; un vale conciliado sin su cruce hace que el control no cuadre (AP-492)")
    void procesadaPorUnaPersona() throws Exception {
        EscenarioDeConciliacion escenarios = escenarios();
        Escenario escenario = escenarios.preparar(salida);
        escenarios.cargarReporteConOtraFecha(escenario, 7);
        escenarios.conciliar(escenario);
        long match = jdbc.queryForObject(
                "SELECT m.id FROM matches m JOIN transacciones_canonicas t ON t.id = m.transaccion_id"
                        + " WHERE t.corte_id = ? AND m.estado = 'PROPUESTO'",
                Long.class,
                escenario.corteId());
        mvc.perform(post("/api/v1/matches/" + match + "/confirmar")
                        .with(UsuariosDePrueba.sesion(usuarios, ANALISTA))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk());

        byte[] libro = descargar(escenario, PROCESADOS, "FuncionesAx_Procesados_");
        assertThat(filas(libro))
                .extracting(fila -> fila.get(NOVEDAD))
                .filteredOn(novedad -> novedad.endsWith("cruce propuesto que confirmó una persona"))
                .hasSize(1);
        Map<String, List<String>> resumen = resumen(libro);
        assertThat(resumen.get("Regla vale-cxc: cruce propuesto que confirmó una persona")
                        .get(1))
                .as("aparte de los exactos de la misma regla")
                .isEqualTo("1");
        assertThat(resumen.get("Regla vale-cxc: igualdad exacta").get(1))
                .isEqualTo(String.valueOf(filas(libro).size() - 1));
        assertThat(controles(resumen)).singleElement().asString().startsWith("Cuadra.");

        jdbc.update(
                "UPDATE transacciones_canonicas SET estado = 'CONCILIADA' WHERE id = (SELECT min(t.id) FROM"
                        + " transacciones_canonicas t WHERE t.corte_id = ? AND t.estado NOT IN"
                        + " ('CONCILIADA','ANULADA'))",
                escenario.corteId());
        assertThat(controles(resumen(descargar(escenario, PROCESADOS, "FuncionesAx_Procesados_"))))
                .singleElement()
                .asString()
                .startsWith("NO CUADRA.");
    }

    @Test
    @DisplayName("CP-052-01-40 Una cuenta por cobrar que el motor concilió con otra autorización sale entre las"
            + " procesadas y lo dice, aparte de las de igualdad exacta (AP-542)")
    void procesadaConOtraAutorizacion() throws Exception {
        EscenarioDeConciliacion escenarios = escenarios();
        Escenario escenario = escenarios.preparar(salida);
        escenarios.cargarReporteConNovedadesDeCaja(escenario);
        escenarios.conciliar(escenario);
        String como = "Regla vale-cxc-por-fecha: la autorización no coincide; el lote, el voucher, el valor y la fecha"
                + " sí coinciden";

        byte[] libro = descargar(escenario, PROCESADOS, "FuncionesAx_Procesados_");
        assertThat(filas(libro))
                .extracting(fila -> fila.get(NOVEDAD))
                .filteredOn(novedad -> novedad.endsWith(como))
                .hasSize(1);
        Map<String, List<String>> resumen = resumen(libro);
        assertThat(resumen.get(como).get(1)).isEqualTo("1");
        assertThat(controles(resumen)).singleElement().asString().startsWith("Cuadra.");
    }

    @Test
    @DisplayName(
            "CP-052-01-14 Con un cruce propuesto por decidir no hay archivos; al rechazarlo, su vale sale entre los"
                    + " rechazados con el asiento que se descartó")
    void despuesDeDecidirLosPropuestos() throws Exception {
        EscenarioDeConciliacion escenarios = escenarios();
        Escenario escenario = escenarios.preparar(salida);
        escenarios.cargarReporteConNovedadesDeCajaYOtraCandidata(escenario);
        escenarios.conciliar(escenario);
        Map<String, Object> propuesto = jdbc.queryForMap(
                "SELECT m.id, t.lote, t.voucher FROM matches m JOIN transacciones_canonicas t ON t.id = m.transaccion_id"
                        + " WHERE t.corte_id = ? AND m.estado = 'PROPUESTO'",
                escenario.corteId());

        for (String archivo : List.of(BANCO, AX, PROCESADOS)) {
            mvc.perform(get(ruta(escenario.corteId(), archivo)).with(UsuariosDePrueba.sesion(usuarios, ANALISTA)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.codigo").value("TRANSICION_INVALIDA"));
        }
        mvc.perform(post("/api/v1/matches/" + propuesto.get("id") + "/rechazar")
                        .with(csrf())
                        .with(UsuariosDePrueba.sesion(usuarios, ANALISTA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"motivo\":\"No es el mismo cobro\"}"))
                .andExpect(status().isOk());

        byte[] libro = descargar(escenario, BANCO, "Rechazados_Banco_" + ultimaCorrida(escenario) + ".xlsx");
        Map<String, String> rechazado = filas(libro).stream()
                .filter(fila -> fila.get("recap").equals(propuesto.get("lote"))
                        && fila.get("vale").equals(propuesto.get("voucher")))
                .findFirst()
                .orElseThrow();
        assertThat(rechazado.get(NOVEDAD)).contains("el cruce propuesto no se confirmó");
        assertThat(rechazado.get("asientoAxRelacionado")).isNotBlank();
        assertThat(controles(resumen(libro))).allMatch(control -> control.startsWith("Cuadra."));
    }

    @Test
    @DisplayName("CP-052-01-15 Sin rechazados el archivo sale igual, con sus encabezados y el resumen en cero")
    void sinRechazados() throws Exception {
        Escenario escenario = conciliado();
        jdbc.update(
                "UPDATE transacciones_canonicas SET estado = 'ANULADA' WHERE corte_id = ? AND estado <> 'CONCILIADA'",
                escenario.corteId());

        byte[] libro = descargar(escenario, BANCO, "Rechazados_Banco_" + ultimaCorrida(escenario) + ".xlsx");

        assertThat(encabezados(libro)).isEqualTo(COLUMNAS_DEL_BANCO);
        assertThat(filas(libro)).isEmpty();
        assertThat(resumen(libro).get("Vales rechazados").subList(1, 3)).containsExactly("0", "0.00");
        assertThat(controles(resumen(libro))).allMatch(control -> control.startsWith("Cuadra."));
    }

    @Test
    @DisplayName("CP-052-01-16 Si un control no cuadra, el archivo sale y el resumen lo dice")
    void controlRoto() throws Exception {
        Escenario escenario = conciliado();
        jdbc.update(
                "UPDATE transacciones_canonicas SET estado = 'NO_CUADRADA' WHERE id = (SELECT min(id) FROM"
                        + " transacciones_canonicas WHERE corte_id = ? AND estado = 'CONCILIADA')",
                escenario.corteId());

        byte[] libro = descargar(escenario, BANCO, "Rechazados_Banco_" + ultimaCorrida(escenario) + ".xlsx");

        assertThat(controles(resumen(libro)))
                .filteredOn(control -> control.startsWith("NO CUADRA."))
                .singleElement()
                .asString()
                .contains("1 vales rechazados con un cruce confirmado");
    }

    @Test
    @DisplayName("CP-052-01-17 Sin conciliar no hay archivos, quien solo consulta no los descarga y un corte que no"
            + " existe no se encuentra")
    void cuandoNoSeDescargan() throws Exception {
        EscenarioDeConciliacion escenarios = escenarios();
        Escenario escenario = escenarios.preparar(salida);
        escenarios.prepararElCorte(escenario);

        for (String archivo : List.of(BANCO, AX, PROCESADOS)) {
            mvc.perform(get(ruta(escenario.corteId(), archivo)).with(UsuariosDePrueba.sesion(usuarios, ANALISTA)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.codigo").value("TRANSICION_INVALIDA"));
            mvc.perform(get(ruta(escenario.corteId(), archivo)).with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                    .andExpect(status().isForbidden());
            mvc.perform(get(ruta(999_999_999, archivo)).with(UsuariosDePrueba.sesion(usuarios, ANALISTA)))
                    .andExpect(status().isNotFound());
        }
    }

    @Test
    @DisplayName(
            "CP-052-01-25 Las líneas de un vale conciliado en varias salen entre las procesadas y lo explican, y el"
                    + " resumen las cuenta, con el nombre ERP (AP-539)")
    void procesadasEnVariasLineas() throws Exception {
        EscenarioDeConciliacion escenarios = escenarios();
        Escenario escenario = escenarios.preparar(salida);
        escenarios.cargarReporteConUnaEnVariasLineas(escenario);
        escenarios.conciliar(escenario);
        long error = jdbc.queryForObject(
                "SELECT min(id) FROM errores_conciliacion WHERE corte_id = ? AND motivo = 'PARTIDA_EN_VARIAS_LINEAS'",
                Long.class,
                escenario.corteId());
        mvc.perform(post("/api/v1/errores/acciones")
                        .with(UsuariosDePrueba.sesion(usuarios, ANALISTA))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"errorIds\":[" + error + "],\"accion\":\"CONCILIAR_VARIAS_LINEAS\","
                                + "\"parametros\":{\"justificacion\":\"Caja lo registró en dos líneas\"}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aplicados[0].errorId").value(error));

        String regla = "Regla partida-en-varias-lineas: varias líneas del ERP que juntas suman el vale";
        byte[] libro = descargar(escenario, PROCESADOS, "FuncionesAx_Procesados_");
        assertThat(filas(libro))
                .extracting(fila -> fila.get(NOVEDAD))
                .filteredOn(novedad -> novedad.endsWith(regla))
                .hasSize(2);
        assertThat(resumen(libro).get(regla).get(1)).isEqualTo("2");
    }

    @Test
    @DisplayName("CP-052-01-18 El vale con otra fecha en AX cuya propuesta rechaza una persona sale como SOLO_FECHA en"
            + " los dos archivos (AP-402)")
    void rechazadoPorLaFecha() throws Exception {
        EscenarioDeConciliacion escenarios = escenarios();
        Escenario escenario = escenarios.preparar(salida);
        escenarios.cargarReporteConOtraFecha(escenario, 7);
        escenarios.conciliar(escenario);
        long match = jdbc.queryForObject(
                "SELECT m.id FROM matches m JOIN transacciones_canonicas t ON t.id = m.transaccion_id"
                        + " WHERE t.corte_id = ? AND m.estado = 'PROPUESTO'",
                Long.class,
                escenario.corteId());
        mvc.perform(post("/api/v1/matches/" + match + "/rechazar")
                        .with(UsuariosDePrueba.sesion(usuarios, ANALISTA))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"motivo\":\"No es la misma venta\"}"))
                .andExpect(status().isOk());

        List<Map<String, String>> delBanco = porCausa(filas(descargar(escenario, BANCO, "Rechazados_Banco_")))
                .get("SOLO_FECHA");
        assertThat(delBanco)
                .singleElement()
                .satisfies(fila -> assertThat(fila.get("diferenciaDias")).startsWith("7"));
        assertThat(porCausa(filas(descargar(escenario, AX, "FuncionesAx_Con_Error_")))
                        .get("SOLO_FECHA"))
                .hasSize(1);
    }

    private Escenario conciliado() throws Exception {
        EscenarioDeConciliacion escenarios = escenarios();
        Escenario escenario = escenarios.preparar(salida);
        escenarios.conciliar(escenario);
        return escenario;
    }

    /**
     * La entrega conciliada con un reporte que trae los textos y, para los dos vales sin registro, una cuenta por cobrar
     * con otro vale y otra con otra fecha.
     */
    private Escenario conCausasDistintas() throws Exception {
        EscenarioDeConciliacion escenarios = escenarios();
        Escenario escenario = escenarios.preparar(salida);
        escenarios.prepararElCorte(escenario);
        List<ValeSinCuenta> sinCuenta = jdbc.query(
                "SELECT lote, voucher, valor_bruto, fecha_transaccion FROM transacciones_canonicas t"
                        + " WHERE corte_id = ? AND NOT EXISTS (SELECT 1 FROM partidas_abiertas_erp p"
                        + " WHERE p.archivo_id = ? AND p.lote = t.lote AND p.voucher = t.voucher) ORDER BY id",
                (fila, n) -> new ValeSinCuenta(
                        fila.getString(1),
                        fila.getString(2),
                        fila.getBigDecimal(3),
                        fila.getObject(4, LocalDate.class)),
                escenario.corteId(),
                escenario.reporte());
        assertThat(sinCuenta).hasSize(2);
        escenarios.cargarReporte("reporte-con-textos.xlsx", conTextos(escenario, sinCuenta));
        escenarios.conciliar(escenario);
        return escenario;
    }

    private static byte[] conTextos(Escenario escenario, List<ValeSinCuenta> sinCuenta) throws Exception {
        byte[] base = GeneradorDeSinteticos.reporteBcDeLaEntrega(PACKS, escenario.fechaCorte(), escenario.semilla());
        try (XSSFWorkbook excel = new XSSFWorkbook(new ByteArrayInputStream(base));
                ByteArrayOutputStream escrito = new ByteArrayOutputStream()) {
            Sheet hoja = excel.getSheetAt(0);
            ValeSinCuenta conOtroVale = sinCuenta.getFirst();
            ValeSinCuenta conOtraFecha = sinCuenta.getLast();
            agregar(hoja, conOtroVale, conOtroVale.voucher() + "9", conOtroVale.fecha(), "ASIENTO-SINT-A");
            agregar(
                    hoja,
                    conOtraFecha,
                    conOtraFecha.voucher(),
                    conOtraFecha.fecha().plusDays(7),
                    "ASIENTO-SINT-B");
            for (int n = 1; n <= hoja.getLastRowNum(); n++) {
                Row fila = hoja.getRow(n);
                // Sin los ceros a la izquierda que el motor quita a los dos lados
                String voucher =
                        celda(fila, "Num. Voucher").getStringCellValue().replaceFirst("^0+", "");
                escribir(fila, "Texto de la transacción", TEXTO + "1 " + voucher);
                escribir(fila, "Texto de la transacción2", TEXTO + "2 " + voucher);
                escribir(fila, "Aprobado por", "PERSONA SINTETICA");
                escribir(fila, "Fecha", celda(fila, "Fecha de vencimiento").getStringCellValue());
            }
            excel.write(escrito);
            return escrito.toByteArray();
        }
    }

    /** Una fila igual a la primera, con las llaves de ese vale, otra autorización y otro asiento. */
    private static void agregar(Sheet hoja, ValeSinCuenta vale, String voucher, LocalDate fecha, String asiento) {
        Row nueva = hoja.createRow(hoja.getLastRowNum() + 1);
        for (Cell celda : hoja.getRow(1)) {
            if (celda.getCellType() == CellType.STRING) {
                nueva.createCell(celda.getColumnIndex()).setCellValue(celda.getStringCellValue());
            }
        }
        escribir(nueva, "Num. Lote", vale.lote());
        escribir(nueva, "Num. Voucher", voucher);
        escribir(nueva, "Num. Autorización", asiento);
        escribir(nueva, "asiento", asiento);
        escribir(nueva, "Fecha de vencimiento", fecha.toString());
        nueva.createCell(columna(hoja, "Importe para liquidar"))
                .setCellValue(vale.valor().doubleValue());
    }

    private static void escribir(Row fila, String columna, String valor) {
        fila.createCell(columna(fila.getSheet(), columna)).setCellValue(valor);
    }

    private static int columna(Sheet hoja, String nombre) {
        for (Cell celda : hoja.getRow(0)) {
            if (celda.getStringCellValue().equals(nombre)) {
                return celda.getColumnIndex();
            }
        }
        throw new IllegalArgumentException("La hoja no tiene la columna " + nombre);
    }

    private static Cell celda(Row fila, String columna) {
        return fila.getCell(columna(fila.getSheet(), columna));
    }

    private byte[] descargar(Escenario escenario, String archivo, String nombre) throws Exception {
        MvcResult iniciada = mvc.perform(
                        get(ruta(escenario.corteId(), archivo)).with(UsuariosDePrueba.sesion(usuarios, ANALISTA)))
                .andExpect(request().asyncStarted())
                .andReturn();
        MvcResult terminada = mvc.perform(asyncDispatch(iniciada))
                .andExpect(status().isOk())
                .andExpect(header().exists(HttpHeaders.CONTENT_DISPOSITION))
                .andReturn();
        assertThat(terminada.getResponse().getHeader(HttpHeaders.CONTENT_DISPOSITION))
                .contains(nombre);
        return terminada.getResponse().getContentAsByteArray();
    }

    private static List<String> encabezados(byte[] libro) throws Exception {
        try (XSSFWorkbook excel = new XSSFWorkbook(new ByteArrayInputStream(libro))) {
            assertThat(excel.getSheetName(1)).isEqualTo("Resumen");
            return textos(excel.getSheetAt(0).getRow(0));
        }
    }

    /** Las filas de la primera hoja, por encabezado; una celda vacía es un texto vacío. */
    private static List<Map<String, String>> filas(byte[] libro) throws Exception {
        List<Map<String, String>> filas = new ArrayList<>();
        try (XSSFWorkbook excel = new XSSFWorkbook(new ByteArrayInputStream(libro))) {
            Sheet hoja = excel.getSheetAt(0);
            List<String> encabezados = textos(hoja.getRow(0));
            for (int n = 1; n <= hoja.getLastRowNum(); n++) {
                List<String> valores = textos(hoja.getRow(n));
                Map<String, String> fila = new LinkedHashMap<>();
                for (int c = 0; c < encabezados.size(); c++) {
                    fila.put(encabezados.get(c), c < valores.size() ? valores.get(c) : "");
                }
                filas.add(fila);
            }
        }
        return filas;
    }

    private static List<String> textos(Row fila) {
        DataFormatter formato = new DataFormatter();
        List<String> textos = new ArrayList<>();
        for (int c = 0; c < fila.getLastCellNum(); c++) {
            textos.add(formato.formatCellValue(fila.getCell(c)));
        }
        return textos;
    }

    private static Map<String, List<Map<String, String>>> porCausa(List<Map<String, String>> filas) {
        Map<String, List<Map<String, String>>> porCausa = new HashMap<>();
        filas.forEach(fila -> porCausa.computeIfAbsent(fila.get(CAUSA), causa -> new ArrayList<>())
                .add(fila));
        return porCausa;
    }

    private static Map<String, List<String>> resumen(byte[] libro) throws Exception {
        Map<String, List<String>> resumen = new LinkedHashMap<>();
        try (XSSFWorkbook excel = new XSSFWorkbook(new ByteArrayInputStream(libro))) {
            for (Row fila : excel.getSheet("Resumen")) {
                List<String> textos = textos(fila);
                resumen.put(textos.getFirst(), textos);
            }
        }
        return resumen;
    }

    private static List<String> controles(Map<String, List<String>> resumen) {
        return resumen.entrySet().stream()
                .filter(dato -> dato.getKey().startsWith("Control: "))
                .map(dato -> dato.getValue().getLast())
                .toList();
    }

    private long ultimaCorrida(Escenario escenario) {
        return jdbc.queryForObject("SELECT max(id) FROM corridas WHERE corte_id = ?", Long.class, escenario.corteId());
    }

    private int contar(String sql, Object... parametros) {
        return jdbc.queryForObject(sql, Integer.class, parametros);
    }

    private EscenarioDeConciliacion escenarios() {
        return new EscenarioDeConciliacion(ingesta, corridas, usuariosConsulta, jdbc);
    }

    private static String ruta(long corte, String archivo) {
        return "/api/v1/cortes/" + corte + "/" + archivo + ".xlsx";
    }
}
