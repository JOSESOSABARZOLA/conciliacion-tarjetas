package com.veris.conciliacion.api.integracion.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * La causa de un error «Sin registro» en la bandeja y en su rastro (SCR-008; OPA-025, OPA-026, OPA-081; AP-405) sobre
 * PostgreSQL 18.7 real. Datos sintéticos.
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
@DisplayName("Causa de un error sin registro (SCR-008; AP-405)")
class CausaDeErroresTest {

    private static final String ANALISTA = "ANALISTA";
    private static final String ASIENTO = "ASIENTO-SINT-A";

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
    private record ValeSinCuenta(
            long id, String lote, String voucher, String autorizacion, BigDecimal valor, LocalDate fecha) {}

    /** Lo que AX tiene en lugar de la cuenta por cobrar del vale. */
    private record EnAx(String voucher, String autorizacion, BigDecimal valor, LocalDate fecha) {}

    @Test
    @DisplayName("CP-036-02-4 Si AX tiene el vale y la autorización intercambiados, la bandeja lo dice con el asiento y"
            + " cómo corregirlo, el resumen lo cuenta aparte y el rastro pone el vale junto a su registro de AX")
    void intercambiados() throws Exception {
        Escenario escenario = preparado();
        List<ValeSinCuenta> sinCuenta = sinCuenta(escenario);
        ValeSinCuenta vale = sinCuenta.getFirst();
        conciliarCon(escenario, vale, new EnAx(vale.autorizacion(), vale.voucher(), vale.valor(), vale.fecha()));

        String fila = fila(escenario, vale);
        assertThat((String) JsonPath.read(fila, "$.motivo")).isEqualTo("SIN_REGISTRO");
        assertThat((String) JsonPath.read(fila, "$.causa")).isEqualTo("VALE_DISTINTO");
        assertThat((String) JsonPath.read(fila, "$.diagnostico.porQue")).isEqualTo("Vale distinto en el ERP");
        assertThat((String) JsonPath.read(fila, "$.diagnostico.quePaso"))
                .isEqualTo("El ERP tiene el vale y la autorización intercambiados en el asiento " + ASIENTO + ": vale "
                        + vale.autorizacion() + ", autorización " + vale.voucher()
                        + ". El lote, el valor y la fecha coinciden.");
        assertThat((String) JsonPath.read(fila, "$.diagnostico.queHacer"))
                .isEqualTo("En el ERP, en el asiento " + ASIENTO + ", ponga vale " + vale.voucher() + " y autorización "
                        + vale.autorizacion() + ", cargue el reporte nuevo y reprocese");

        String otra = fila(escenario, sinCuenta.getLast());
        assertThat((String) JsonPath.read(otra, "$.causa")).isEqualTo("SIN_REGISTRO_AX");
        assertThat((String) JsonPath.read(otra, "$.diagnostico.porQue")).isEqualTo("Sin registro contable");
        assertThat((String) JsonPath.read(otra, "$.diagnostico.quePaso")).startsWith("No hay en el reporte del ERP");

        String resumen = contenido("/api/v1/cortes/" + escenario.corteId() + "/errores/resumen");
        List<List<Map<String, Object>>> causas =
                JsonPath.read(resumen, "$.porMotivo[?(@.motivo == 'SIN_REGISTRO')].causas");
        assertThat(causas.getFirst())
                .containsExactly(
                        Map.of("causa", "VALE_DISTINTO", "etiqueta", "Vale distinto en el ERP", "cantidad", 1),
                        Map.of("causa", "SIN_REGISTRO_AX", "etiqueta", "Sin registro en el ERP", "cantidad", 1));
        List<List<Object>> delResto = JsonPath.read(resumen, "$.porMotivo[?(@.motivo != 'SIN_REGISTRO')].causas");
        assertThat(delResto)
                .isNotEmpty()
                .allSatisfy(vacias -> assertThat(vacias).isEmpty());

        mvc.perform(get(rastro(vale)).with(UsuariosDePrueba.sesion(usuarios, ANALISTA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.error.etiqueta").value("Vale distinto en el ERP"))
                .andExpect(jsonPath("$.comparacion.causa").value("VALE_DISTINTO"))
                .andExpect(jsonPath("$.comparacion.vale.voucher").value(vale.voucher()))
                .andExpect(jsonPath("$.comparacion.vale.autorizacion").value(vale.autorizacion()))
                .andExpect(jsonPath("$.comparacion.cuentas.length()").value(1))
                .andExpect(jsonPath("$.comparacion.cuentas[0].asiento").value(ASIENTO))
                .andExpect(jsonPath("$.comparacion.cuentas[0].voucher").value(vale.autorizacion()))
                .andExpect(jsonPath("$.comparacion.cuentas[0].noCoinciden[0]").value("voucher"))
                .andExpect(jsonPath("$.comparacion.cuentas[0].noCoinciden[1]").value("autorizacion"))
                .andExpect(jsonPath("$.comparacion.cuentas[0].noCoinciden.length()")
                        .value(2));
        mvc.perform(get(rastro(sinCuenta.getLast())).with(UsuariosDePrueba.sesion(usuarios, ANALISTA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.error.etiqueta").value("Sin registro contable"))
                .andExpect(jsonPath("$.comparacion").isEmpty());
        assertThat(causaDelExcel(escenario))
                .as("la misma causa que el archivo de rechazados del banco")
                .containsEntry(vale.voucher(), "VALE_DISTINTO")
                .containsEntry(sinCuenta.getLast().voucher(), "SIN_REGISTRO_AX");
    }

    @Test
    @DisplayName("CP-036-02-5 Con otro vale, otro importe u otra fecha en AX, el error dice cuál es y coincide con el"
            + " archivo de rechazados del banco; un error descartado ya no lleva causa")
    void otrasCausas() throws Exception {
        Escenario escenario = preparado();
        List<ValeSinCuenta> sinCuenta = sinCuenta(escenario);
        ValeSinCuenta vale = sinCuenta.getFirst();

        conciliarCon(
                escenario,
                vale,
                new EnAx(vale.voucher() + "9", "OTRA-SINT", vale.valor(), vale.fecha()),
                sinCuenta.getLast(),
                new EnAx(
                        sinCuenta.getLast().voucher(),
                        "OTRA-SINT",
                        sinCuenta.getLast().valor().add(BigDecimal.ONE),
                        sinCuenta.getLast().fecha()));

        assertThat((String) JsonPath.read(fila(escenario, vale), "$.diagnostico.quePaso"))
                .isEqualTo("El ERP tiene el mismo lote, valor y fecha, pero con otro número de vale: " + vale.voucher()
                        + "9 (asiento " + ASIENTO + ").");
        String otroValor = fila(escenario, sinCuenta.getLast());
        assertThat((String) JsonPath.read(otroValor, "$.causa")).isEqualTo("VALOR_DISTINTO");
        assertThat((String) JsonPath.read(otroValor, "$.diagnostico.porQue")).isEqualTo("Valor distinto en el ERP");
        assertThat((String) JsonPath.read(otroValor, "$.diagnostico.quePaso"))
                .contains(sinCuenta.getLast().valor().add(BigDecimal.ONE).toPlainString());
        assertThat((String) JsonPath.read(otroValor, "$.valorParecido"))
                .isEqualTo(sinCuenta.getLast().valor().add(BigDecimal.ONE).toPlainString());
        assertThat((String) JsonPath.read(otroValor, "$.diferenciaParecida")).isEqualTo("-1.00");
        assertThat((String) JsonPath.read(otroValor, "$.diferencia"))
                .as("la reservada a una cuenta candidata")
                .isNull();
        assertThat((String) JsonPath.read(fila(escenario, vale), "$.valorParecido"))
                .as("solo con otro importe")
                .isNull();
        assertThat(causaDelExcel(escenario))
                .containsEntry(vale.voucher(), "VALE_DISTINTO")
                .containsEntry(sinCuenta.getLast().voucher(), "VALOR_DISTINTO");

        // Otra fecha, y después de descartarlo
        jdbc.update(
                "UPDATE partidas_abiertas_erp SET voucher = ?, fecha = fecha + 3 WHERE asiento_erp = ? AND lote = ?"
                        + " AND valor = ? AND vigente",
                vale.voucher(),
                ASIENTO,
                vale.lote(),
                vale.valor());
        String otraFecha = fila(escenario, vale);
        assertThat((String) JsonPath.read(otraFecha, "$.causa")).isEqualTo("SOLO_FECHA");
        assertThat((String) JsonPath.read(otraFecha, "$.diagnostico.quePaso"))
                .isEqualTo("El ERP tiene el mismo lote, vale y valor, pero con fecha de 3 días después (asiento "
                        + ASIENTO + ").");

        long analista = usuarios.asegurar("analista.causas@sintetico.invalid", "Prueba " + ANALISTA, ANALISTA);
        jdbc.update(
                "UPDATE errores_conciliacion SET estado = 'DESCARTADO', justificacion = 'Prueba', resuelto_por = ?,"
                        + " resuelto_at = now() WHERE transaccion_id = ?",
                analista,
                vale.id());
        String descartado = fila(escenario, vale);
        assertThat((String) JsonPath.read(descartado, "$.causa")).isNull();
        assertThat((String) JsonPath.read(descartado, "$.diagnostico.porQue")).isEqualTo("Sin registro contable");
    }

    private EscenarioDeConciliacion escenarios() {
        return new EscenarioDeConciliacion(ingesta, corridas, usuariosConsulta, jdbc);
    }

    private Escenario preparado() throws Exception {
        Escenario escenario = escenarios().preparar(salida);
        escenarios().prepararElCorte(escenario);
        return escenario;
    }

    private List<ValeSinCuenta> sinCuenta(Escenario escenario) {
        List<ValeSinCuenta> sinCuenta = jdbc.query(
                "SELECT id, lote, voucher, autorizacion, valor_bruto, fecha_transaccion FROM transacciones_canonicas t"
                        + " WHERE corte_id = ? AND NOT EXISTS (SELECT 1 FROM partidas_abiertas_erp p"
                        + " WHERE p.archivo_id = ? AND p.lote = t.lote AND p.voucher = t.voucher) ORDER BY id",
                (fila, n) -> new ValeSinCuenta(
                        fila.getLong(1),
                        fila.getString(2),
                        fila.getString(3),
                        fila.getString(4),
                        fila.getBigDecimal(5),
                        fila.getObject(6, LocalDate.class)),
                escenario.corteId(),
                escenario.reporte());
        assertThat(sinCuenta).hasSize(2);
        return sinCuenta;
    }

    private void conciliarCon(Escenario escenario, ValeSinCuenta vale, EnAx enAx) throws Exception {
        conciliar(escenario, Map.of(vale, enAx));
    }

    private void conciliarCon(Escenario escenario, ValeSinCuenta vale, EnAx enAx, ValeSinCuenta otro, EnAx delOtro)
            throws Exception {
        conciliar(escenario, Map.of(vale, enAx, otro, delOtro));
    }

    /** Concilia con el reporte sintético y, además, una cuenta por cobrar con esos datos en el lote de cada vale. */
    private void conciliar(Escenario escenario, Map<ValeSinCuenta, EnAx> enAx) throws Exception {
        byte[] base = GeneradorDeSinteticos.reporteBcDeLaEntrega(
                Path.of(ConfiguracionDePrueba.RUTA_PACKS), escenario.fechaCorte(), escenario.semilla());
        try (XSSFWorkbook excel = new XSSFWorkbook(new ByteArrayInputStream(base));
                ByteArrayOutputStream escrito = new ByteArrayOutputStream()) {
            Sheet hoja = excel.getSheetAt(0);
            enAx.forEach((vale, cuenta) -> agregar(hoja, vale.lote(), cuenta));
            excel.write(escrito);
            escenarios().cargarReporte("reporte-con-causas.xlsx", escrito.toByteArray());
        }
        escenarios().conciliar(escenario);
    }

    /** Una fila igual a la primera, con esos datos. */
    private static void agregar(Sheet hoja, String lote, EnAx cuenta) {
        Row nueva = hoja.createRow(hoja.getLastRowNum() + 1);
        for (Cell celda : hoja.getRow(1)) {
            if (celda.getCellType() == CellType.STRING) {
                nueva.createCell(celda.getColumnIndex()).setCellValue(celda.getStringCellValue());
            }
        }
        escribir(nueva, "Num. Lote", lote);
        escribir(nueva, "Num. Voucher", cuenta.voucher());
        escribir(nueva, "Num. Autorización", cuenta.autorizacion());
        escribir(nueva, "asiento", ASIENTO);
        escribir(nueva, "Fecha de vencimiento", cuenta.fecha().toString());
        nueva.createCell(columna(hoja, "Importe para liquidar"))
                .setCellValue(cuenta.valor().doubleValue());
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

    /** El error del vale, como sale en la bandeja. */
    private String fila(Escenario escenario, ValeSinCuenta vale) throws Exception {
        List<Object> filas = JsonPath.read(
                contenido("/api/v1/cortes/" + escenario.corteId() + "/errores?size=500"),
                "$.content[?(@.transaccionId == " + vale.id() + ")]");
        assertThat(filas).hasSize(1);
        return JsonPath.parse(filas.getFirst()).jsonString();
    }

    private String rastro(ValeSinCuenta vale) {
        return "/api/v1/errores/"
                + jdbc.queryForObject(
                        "SELECT id FROM errores_conciliacion WHERE transaccion_id = ?", Long.class, vale.id())
                + "/rastro";
    }

    private String contenido(String ruta) throws Exception {
        return mvc.perform(get(ruta).with(UsuariosDePrueba.sesion(usuarios, ANALISTA)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
    }

    /** La causa de cada vale en el archivo de rechazados del banco, por número de vale. */
    private Map<String, String> causaDelExcel(Escenario escenario) throws Exception {
        MvcResult iniciada = mvc.perform(get("/api/v1/cortes/" + escenario.corteId() + "/rechazados-banco.xlsx")
                        .with(UsuariosDePrueba.sesion(usuarios, ANALISTA)))
                .andExpect(request().asyncStarted())
                .andReturn();
        byte[] libro = mvc.perform(asyncDispatch(iniciada))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray();
        Map<String, String> causas = new HashMap<>();
        DataFormatter formato = new DataFormatter();
        try (XSSFWorkbook excel = new XSSFWorkbook(new ByteArrayInputStream(libro))) {
            Sheet hoja = excel.getSheet("Rechazados");
            for (int n = 1; n <= hoja.getLastRowNum(); n++) {
                Row fila = hoja.getRow(n);
                causas.put(
                        formato.formatCellValue(fila.getCell(columna(hoja, "vale"))),
                        formato.formatCellValue(fila.getCell(columna(hoja, "causaRechazo"))));
            }
        }
        return causas;
    }
}
