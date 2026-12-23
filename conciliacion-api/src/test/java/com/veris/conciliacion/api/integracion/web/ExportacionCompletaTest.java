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
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaService;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaService;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioService;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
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
@DisplayName("Exportación al ERP y exportables (SCR-013, SCR-015; HU-044, HU-045, HU-046, HU-052)")
class ExportacionCompletaTest {

    private static final String FECHA_CONTABLE = "2026-12-03";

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
    @DisplayName("CP-044-03-1 La vista previa valida, cuadra el control contable con lo que declara el liquidador y"
            + " muestra las líneas sin guardar nada; un auditor no puede pedirla")
    void vistaPrevia() throws Exception {
        long corte = conciliado().corteId();

        String opciones = mvc.perform(get("/api/v1/cortes/" + corte + "/exportacion/opciones")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plantillas[0].plantilla").value("CXC"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        int lineas = JsonPath.read(opciones, "$.plantillas[0].lineas");
        String total = JsonPath.read(opciones, "$.plantillas[0].total");
        int errores = JsonPath.read(opciones, "$.erroresPendientes");
        assertThat(lineas).isPositive();
        assertThat(errores).isPositive();

        String vista = mvc.perform(previsualizar("ANALISTA", corte, true))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.control.cxc").value(total))
                .andExpect(jsonPath("$.control.cuadra").value(true))
                .andExpect(jsonPath("$.preview[0].plantilla").value("CXC"))
                .andExpect(jsonPath("$.preview[0].lineas.length()").value(Math.min(50, lineas)))
                .andExpect(jsonPath("$.preview[0].lineas[0].nroLinea").value(1))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(JsonPath.<List<Boolean>>read(vista, "$.validaciones[*].ok")).containsOnly(true);
        assertThat(new BigDecimal(JsonPath.<String>read(vista, "$.control.banco")))
                .isEqualByComparingTo(new BigDecimal(total)
                        .add(new BigDecimal(JsonPath.<String>read(vista, "$.control.erroresMasSobrantes"))));
        assertThat(JsonPath.<Map<String, String>>read(vista, "$.preview[0].lineas[0].campos"))
                .isNotEmpty();

        mvc.perform(previsualizar("ANALISTA", corte, false))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.validaciones[?(@.regla == 'ERRORES_ABIERTOS')].ok")
                        .value(org.hamcrest.Matchers.contains(false)));
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM exportaciones_erp WHERE corte_id = ?", Integer.class, corte))
                .isZero();
        mvc.perform(previsualizar("AUDITOR", corte, true)).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("CP-045-02-1 Entregado y contabilizado con su documento: los vales quedan contabilizados y se llega"
            + " al documento desde cada uno; las transiciones fuera de EST-07 y el modo piloto se rechazan")
    void entregarYContabilizar() throws Exception {
        long corte = conciliado().corteId();
        mvc.perform(generar(corte, ",\"modo\":\"PILOTO\"")).andExpect(status().isBadRequest());
        long exportacion = generada(corte);

        mvc.perform(transicion(exportacion, "documento-erp", documento("BC-0001")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("TRANSICION_INVALIDA"));
        mvc.perform(transicion(exportacion, "depositada", "{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("DEPOSITADA"));
        mvc.perform(transicion(exportacion, "depositada", "{}")).andExpect(status().isConflict());
        mvc.perform(transicion(exportacion, "documento-erp", "{\"numeroDocumentoErp\":\" \"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(transicion(exportacion, "documento-erp", documento("BC-0001")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("CONTABILIZADA"));

        assertThat(jdbc.queryForList(
                        "SELECT DISTINCT t.estado FROM exportacion_detalle d"
                                + " JOIN transacciones_canonicas t ON t.id = d.transaccion_id WHERE d.exportacion_id = ?",
                        String.class,
                        exportacion))
                .containsExactly("CONTABILIZADA");
        mvc.perform(get("/api/v1/cortes/" + corte + "/transacciones")
                        .param("estado", "CONTABILIZADA")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].numeroDiarioAx").value("BC-0001"));
        mvc.perform(get("/api/v1/exportaciones")
                        .param("corteId", Long.toString(corte))
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(exportacion))
                .andExpect(jsonPath("$[0].estado").value("CONTABILIZADA"))
                .andExpect(jsonPath("$[0].numeroDocumentoErp").value("BC-0001"))
                .andExpect(jsonPath("$[0].contabilizadoAt").isNotEmpty());
        mvc.perform(get("/api/v1/exportaciones")
                        .param("modo", "PILOTO")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isBadRequest());
        assertThat(auditadas("DOCUMENTO_ERP_REGISTRADO", exportacion)).isEqualTo(1);

        mvc.perform(transicion(exportacion, "anular", anulacion(true))).andExpect(status().isConflict());
        mvc.perform(transicion(exportacion, "fallida", "{\"errorDetalle\":\"Rechazado\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("CP-046-01-1 Un archivo rechazado por el ERP se anula con su motivo y la confirmación de que no se"
            + " importó; sus vales vuelven a conciliados y el archivo nuevo trae los mismos")
    void rechazarAnularYRegenerar() throws Exception {
        long corte = conciliado().corteId();
        long exportacion = generada(corte);
        Map<String, Object> primera =
                jdbc.queryForMap("SELECT total_lineas, total_valor FROM exportaciones_erp WHERE id = ?", exportacion);

        mvc.perform(transicion(exportacion, "depositada", "{}")).andExpect(status().isOk());
        mvc.perform(transicion(exportacion, "fallida", "{\"errorDetalle\":\"La cuenta no existe en el ERP\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("FALLIDA"));
        mvc.perform(transicion(exportacion, "anular", anulacion(false)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detalles[0].campo").value("confirmaNoImportadaEnErp"));
        mvc.perform(transicion(exportacion, "anular", "{\"confirmaNoImportadaEnErp\":true}"))
                .andExpect(status().isBadRequest());
        mvc.perform(transicion(exportacion, "anular", anulacion(true)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("ANULADA"));

        assertThat(jdbc.queryForMap(
                        "SELECT bool_and(d.anulada) AS anuladas, bool_and(t.estado = 'CONCILIADA') AS conciliados,"
                                + " max(e.error_detalle) AS detalle"
                                + " FROM exportacion_detalle d JOIN transacciones_canonicas t ON t.id = d.transaccion_id"
                                + " JOIN exportaciones_erp e ON e.id = d.exportacion_id WHERE d.exportacion_id = ?",
                        exportacion))
                .containsEntry("anuladas", true)
                .containsEntry("conciliados", true)
                .containsEntry("detalle", "La cuenta no existe en el ERP");
        assertThat(auditadas("EXPORT_ANULADA", exportacion)).isEqualTo(1);
        mvc.perform(transicion(exportacion, "anular", anulacion(true))).andExpect(status().isConflict());

        long nueva = generada(corte);
        assertThat(jdbc.queryForMap("SELECT total_lineas, total_valor FROM exportaciones_erp WHERE id = ?", nueva))
                .isEqualTo(primera);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM exportacion_detalle a JOIN exportacion_detalle b"
                                + " ON a.transaccion_id = b.transaccion_id"
                                + " WHERE a.exportacion_id = ? AND b.exportacion_id = ?",
                        Integer.class,
                        exportacion,
                        nueva))
                .isEqualTo(primera.get("total_lineas"));
    }

    @Test
    @DisplayName("CP-052-01-1 Los exportables de lo conciliado y de los errores se descargan, quedan registrados con su"
            + " huella y auditados; lo conciliado suma lo que va al ERP y cada error trae su motivo")
    void exportables() throws Exception {
        long corte = conciliado().corteId();
        String total = JsonPath.read(
                mvc.perform(get("/api/v1/cortes/" + corte + "/exportacion/opciones")
                                .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                        .andReturn()
                        .getResponse()
                        .getContentAsString(),
                "$.plantillas[0].total");

        byte[] conciliado = descargar("/api/v1/cortes/" + corte + "/exportables/conciliado.xlsx");
        List<List<String>> filas = filas(conciliado);
        assertThat(filas.getFirst()).startsWith("Liquidación", "Vale", "Lote");
        sinDiseno(conciliado);
        BigDecimal suma = filas.stream()
                .skip(1)
                .map(fila -> new BigDecimal(fila.get(5)))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(suma).isEqualByComparingTo(new BigDecimal(total));
        assertThat(filas.getFirst())
                .as("las fechas, al final (AP-402)")
                .endsWith("Fecha del vale", "Fecha en AX", "Días de diferencia (AX − vale)");
        assertThat(filas.stream().skip(1)).allSatisfy(fila -> {
            assertThat(fila.get(10)).isEqualTo(fila.get(11));
            assertThat(fila.get(12)).isEqualTo("0");
        });

        byte[] errores = descargar("/api/v1/cortes/" + corte + "/exportables/errores.xlsx");
        List<List<String>> deErrores = filas(errores);
        assertThat(deErrores)
                .hasSize(1
                        + jdbc.queryForObject(
                                "SELECT count(*) FROM errores_conciliacion WHERE corte_id = ?", Integer.class, corte));
        List<String> cabecera = deErrores.getFirst();
        assertThat(cabecera)
                .as("el rastro de cada error, en el Excel interno (AP-276)")
                .contains(
                        "Fecha del vale",
                        "Liquidación",
                        "Archivo",
                        "Fila",
                        "Cuentas por cobrar candidatas",
                        "Corrida",
                        "Abierto el",
                        "Reprocesos",
                        "Última acción");
        for (String columna : List.of("Motivo", "Fecha del vale", "Archivo", "Fila", "Corrida", "Abierto el")) {
            int indice = cabecera.indexOf(columna);
            assertThat(deErrores.stream().skip(1).map(fila -> fila.get(indice)))
                    .as(columna)
                    .allSatisfy(valor -> assertThat(valor).isNotBlank());
        }
        int candidatas = cabecera.indexOf("Cuentas por cobrar candidatas");
        assertThat(deErrores.stream().skip(1).map(fila -> fila.get(candidatas)))
                .as("la colisión lleva sus dos candidatas, con su asiento y su importe")
                .anySatisfy(valor -> assertThat(valor).matches("\\S.* \\(\\d+\\.\\d{2}\\); \\S.* \\(\\d+\\.\\d{2}\\)"));

        List<Map<String, Object>> registrados = jdbc.queryForList(
                "SELECT id, tipo, hash_sha256, total_filas FROM exportables_excel WHERE periodo LIKE ? ORDER BY id",
                jdbc.queryForObject("SELECT fecha_desde FROM cortes WHERE id = ?", java.time.LocalDate.class, corte)
                        + " a %");
        assertThat(registrados).hasSize(2);
        assertThat(registrados.get(0))
                .containsEntry("tipo", "CONCILIADO_PERIODO")
                .containsEntry("hash_sha256", sha256(conciliado))
                .containsEntry("total_filas", filas.size() - 1);
        assertThat(registrados.get(1))
                .containsEntry("tipo", "ERRORES_NO_CRUZADOS")
                .containsEntry("hash_sha256", sha256(errores));
        for (Map<String, Object> registrado : registrados) {
            long id = ((Number) registrado.get("id")).longValue();
            assertThat(auditadas("EXPORTABLE_EXCEL_GENERADO", id)).isEqualTo(1);
            assertThat(auditadas("EXPORTABLE_DESCARGADO", id)).isEqualTo(1);
        }

        mvc.perform(get("/api/v1/exportables")
                        .param("tipo", "ERRORES_NO_CRUZADOS")
                        .param("size", "1")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].tipo").value("ERRORES_NO_CRUZADOS"))
                .andExpect(jsonPath("$.content[0].hash").value(sha256(errores)))
                .andExpect(jsonPath("$.content[0].generadoPor").value("Prueba AUDITOR"));
        mvc.perform(get("/api/v1/exportables").param("tipo", "OTRO").with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("CP-052-01-19 En el Excel de lo conciliado, el vale que una persona confirmó con otra fecha en AX"
            + " lleva las dos fechas y los días que las separan (AP-402)")
    void conciliadoConOtraFecha() throws Exception {
        EscenarioDeConciliacion escenarios = new EscenarioDeConciliacion(ingesta, corridas, usuariosConsulta, jdbc);
        Escenario escenario = escenarios.preparar(salida);
        escenarios.cargarReporteConOtraFecha(escenario, 7);
        escenarios.conciliar(escenario);
        long match = jdbc.queryForObject(
                "SELECT m.id FROM matches m JOIN transacciones_canonicas t ON t.id = m.transaccion_id"
                        + " WHERE t.corte_id = ? AND m.estado = 'PROPUESTO'",
                Long.class,
                escenario.corteId());
        mvc.perform(post("/api/v1/matches/" + match + "/confirmar")
                        .with(UsuariosDePrueba.sesion(usuarios, "ANALISTA"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk());

        List<List<String>> distintas =
                filas(descargar("/api/v1/cortes/" + escenario.corteId() + "/exportables/conciliado.xlsx")).stream()
                        .skip(1)
                        .filter(fila -> !"0".equals(fila.get(12)))
                        .toList();
        assertThat(distintas).singleElement().satisfies(fila -> {
            assertThat(fila.get(12)).isEqualTo("7");
            assertThat(LocalDate.parse(fila.get(11)))
                    .isEqualTo(LocalDate.parse(fila.get(10)).plusDays(7));
        });
    }

    private Escenario conciliado() throws Exception {
        EscenarioDeConciliacion escenarios = new EscenarioDeConciliacion(ingesta, corridas, usuariosConsulta, jdbc);
        Escenario escenario = escenarios.preparar(salida);
        escenarios.conciliar(escenario);
        return escenario;
    }

    private RequestBuilder previsualizar(String rol, long corte, boolean confirmarParcial) {
        return post("/api/v1/exportaciones/previsualizar")
                .with(UsuariosDePrueba.sesion(usuarios, rol))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"corteId\":" + corte + ",\"fechaContable\":\"" + FECHA_CONTABLE
                        + "\",\"plantillas\":[\"CXC\"],\"confirmarParcial\":" + confirmarParcial + "}");
    }

    private RequestBuilder generar(long corte, String extra) {
        return post("/api/v1/exportaciones")
                .with(UsuariosDePrueba.sesion(usuarios, "ANALISTA"))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"corteId\":" + corte + ",\"fechaContable\":\"" + FECHA_CONTABLE
                        + "\",\"plantillas\":[\"CXC\"],\"confirmarParcial\":true" + extra + "}");
    }

    private long generada(long corte) throws Exception {
        String respuesta = mvc.perform(generar(corte, ""))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return ((Number) JsonPath.read(respuesta, "$.archivos[0].id")).longValue();
    }

    private RequestBuilder transicion(long exportacion, String accion, String cuerpo) {
        return post("/api/v1/exportaciones/" + exportacion + "/" + accion)
                .with(UsuariosDePrueba.sesion(usuarios, "CONTADORA"))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(cuerpo);
    }

    private static String documento(String numero) {
        return "{\"numeroDocumentoErp\":\"" + numero + "\",\"fechaImportacion\":\"" + FECHA_CONTABLE + "\"}";
    }

    private static String anulacion(boolean confirma) {
        return "{\"motivo\":\"El ERP lo rechazó\",\"confirmaNoImportadaEnErp\":" + confirma + "}";
    }

    private byte[] descargar(String ruta) throws Exception {
        MvcResult iniciada = mvc.perform(get(ruta).with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(request().asyncStarted())
                .andReturn();
        return mvc.perform(asyncDispatch(iniciada))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray();
    }

    private static List<List<String>> filas(byte[] libro) throws Exception {
        List<List<String>> filas = new ArrayList<>();
        try (XSSFWorkbook excel = new XSSFWorkbook(new ByteArrayInputStream(libro))) {
            Sheet hoja = excel.getSheetAt(0);
            for (Row fila : hoja) {
                List<String> celdas = new ArrayList<>();
                for (int i = 0; i < fila.getLastCellNum(); i++) {
                    celdas.add(fila.getCell(i) == null ? "" : fila.getCell(i).getStringCellValue());
                }
                filas.add(celdas);
            }
        }
        return filas;
    }

    /** Los exportables no llevan el diseño del libro de cuadre (AP-400): Calibri, negrita y columnas de 22. */
    private static void sinDiseno(byte[] libro) throws Exception {
        try (XSSFWorkbook excel = new XSSFWorkbook(new ByteArrayInputStream(libro))) {
            XSSFSheet hoja = excel.getSheetAt(0);
            XSSFCellStyle encabezado = hoja.getRow(0).getCell(0).getCellStyle();
            assertThat(encabezado.getFont().getFontName()).isEqualTo("Calibri");
            assertThat(encabezado.getFont().getBold()).isTrue();
            assertThat(encabezado.getFillPattern()).isEqualTo(FillPatternType.NO_FILL);
            assertThat(hoja.getRow(1).getCell(0).getCellStyle().getIndex()).isZero();
            assertThat(hoja.getColumnWidth(0)).isEqualTo(22 * 256);
            assertThat(hoja.getPaneInformation()).isNull();
            assertThat(hoja.getTabColor()).isNull();
        }
    }

    private int auditadas(String accion, long registro) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM auditoria WHERE accion = ? AND registro_id = ?", Integer.class, accion, registro);
    }

    private static String sha256(byte[] contenido) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(contenido));
    }
}
