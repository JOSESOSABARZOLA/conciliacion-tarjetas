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
import com.veris.conciliacion.api.integracion.ingesta.ArchivosSinteticos;
import com.veris.conciliacion.api.sinteticos.GeneradorDeSinteticos;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaService;
import com.veris.conciliacion.batch.aplicacion.ingesta.EntradaArchivo;
import com.veris.conciliacion.batch.aplicacion.ingesta.EstadoArchivo;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaService;
import com.veris.conciliacion.batch.aplicacion.ingesta.OrigenArchivo;
import com.veris.conciliacion.batch.aplicacion.ingesta.ResultadoRecepcion;
import com.veris.conciliacion.batch.aplicacion.ingesta.TipoInsumo;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioService;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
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
 * Las filas observadas de un archivo y el reporte para el liquidador (SCR-003, SCR-006; OPA-082, OPA-083; AP-276),
 * de punta a punta sobre PostgreSQL 18.7 real. La entrega sintética lleva un dato en una columna sin título en una
 * fila de detalle de DC, que queda observada sin descuadrar su bloque (AP-263). Datos sintéticos.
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
@DisplayName("Filas observadas y reporte para el liquidador (SCR-003, SCR-006; HU-015, HU-052)")
class ReporteBancoTest {

    private static final String DC = "LIQUIDADOS_DC.XLS";
    private static final String DATO_SUELTO = "DATO-SUELTO";
    /** El mes 13 no existe. */
    private static final int FECHA_QUE_NO_ES_FECHA = 20261340;

    private static final Duration ESPERA = Duration.ofSeconds(60);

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

    @Test
    @DisplayName("CP-015-03-4 Las filas observadas de un archivo traen su línea, su motivo y su contenido tal como"
            + " llegó, leído del original; las de AX, sin las columnas con datos personales (PM-08)")
    void filasObservadas() throws Exception {
        Preparado preparado = preparar();

        String filas = mvc.perform(get("/api/v1/archivos/" + preparado.dc() + "/filas-observadas")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nombre").value(DC))
                .andExpect(jsonPath("$.estado").isString())
                .andExpect(jsonPath("$.motivoDelRechazo").isEmpty())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.filas[0].fila").value(preparado.lineaObservada()))
                .andExpect(jsonPath("$.filas[0].tipo").value("OBSERVADA"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(JsonPath.<String>read(filas, "$.filas[0].motivo")).contains("no tiene título");
        assertThat(JsonPath.<List<String>>read(filas, "$.filas[0].contenido[*].valor"))
                .as("la fila tal como llegó, con el dato fuera de la cabecera")
                .contains(DATO_SUELTO);
        assertThat(JsonPath.<List<String>>read(filas, "$.filas[0].contenido[*].columna"))
                .contains("EUN5NU");

        long reporte = cargarReporteConUnaFilaSinLote(preparado.escenario());
        String deAx = mvc.perform(get("/api/v1/archivos/" + reporte + "/filas-observadas")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(JsonPath.<List<String>>read(deAx, "$.filas[0].contenido[*].columna"))
                .contains("Num. Voucher")
                .doesNotContain("Texto de la transacción2");

        mvc.perform(get("/api/v1/archivos/999999999/filas-observadas")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("AP-285 Un registro de inicio con una fecha de pago que no es una fecha se ve en las filas observadas"
            + " del archivo, con su contenido, sin contar dos veces en la ecuación de registros")
    void fechaDePagoQueNoEsFecha() throws Exception {
        Path packs = Path.of(ConfiguracionDePrueba.RUTA_PACKS);
        Map<String, byte[]> exceles = new LinkedHashMap<>(GeneradorDeSinteticos.excelesDeLaEntrega(
                packs, ArchivosSinteticos.nuevoCorte(), ArchivosSinteticos.nuevaSemilla()));
        int[] linea = new int[1];
        exceles.put(DC, conFechaDePagoQueNoEsFecha(exceles.get(DC), linea));
        long zip = escenarios().recibirEntrega(zip(exceles));
        long dc = jdbc.queryForObject(
                "SELECT id FROM archivos_ingestados WHERE archivo_padre_id = ? AND nombre_original = ?",
                Long.class,
                zip,
                DC);

        String filas = mvc.perform(get("/api/v1/archivos/" + dc + "/filas-observadas")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.filas[0].fila").value(linea[0]))
                .andExpect(jsonPath("$.filas[0].tipo").value("OBSERVADA"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(JsonPath.<String>read(filas, "$.filas[0].motivo")).contains("fecha de pago");
        assertThat(JsonPath.<List<String>>read(filas, "$.filas[0].contenido[*].columna"))
                .contains("EUOENU");
        assertThat(jdbc.queryForObject(
                        "SELECT metadatos->'registros'->'observadas' FROM archivos_ingestados WHERE id = ?",
                        String.class,
                        dc))
                .as("la fila ya cuenta como excluida: no se observa dos veces (CA-016-02)")
                .isEqualTo("[]");
    }

    @Test
    @DisplayName("CP-052-01-4 El reporte para el liquidador lleva sus vales rechazados, sus filas observadas, sus"
            + " archivos rechazados y las acreditaciones que no cuadran, sin ningún dato de AX ni de caja (D-T3); su"
            + " descarga queda en la auditoría (D-T4) y quien solo consulta no lo descarga (D-T2)")
    void reporteParaElBanco() throws Exception {
        Preparado preparado = preparar();
        long corte = preparado.escenario().corteId();
        LocalDate hasta = jdbc.queryForObject("SELECT fecha_hasta FROM cortes WHERE id = ?", LocalDate.class, corte);
        long roto = rechazado("LIQUIDADOS_ROTO.XLS", libroSinElLayout("ROTO"), hasta.plusDays(1));
        // Un Excel válido de otra semilla: el DC de la entrega ya se recibió dentro del ZIP y sería un repetido
        byte[] otroDc = GeneradorDeSinteticos.excelesDeLaEntrega(
                        Path.of(ConfiguracionDePrueba.RUTA_PACKS),
                        preparado.escenario().fechaCorte(),
                        ArchivosSinteticos.nuevaSemilla())
                .get(DC);
        rechazado("LIQUIDADOS_" + "DI.XLS", otroDc, hasta.plusDays(1));
        rechazado("LIQUIDADOS_FUERA.XLS", libroSinElLayout("FUERA"), hasta.plusDays(9));

        // La descarga es asíncrona: se espera a que termine antes de leer el libro (AP-287)
        MvcResult iniciada = mvc.perform(get(reporte(corte)).with(UsuariosDePrueba.sesion(usuarios, "ANALISTA")))
                .andExpect(request().asyncStarted())
                .andReturn();
        byte[] reporte = mvc.perform(asyncDispatch(iniciada))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray();
        Map<String, List<List<String>>> hojas = hojas(reporte);

        assertThat(hojas.keySet())
                .containsExactly(
                        "Corte",
                        "Vales rechazados",
                        "Filas con observaciones",
                        "Archivos rechazados",
                        "Acreditaciones");
        assertThat(hojas.get("Corte").get(1)).containsExactly("Liquidador", "Diners Club");
        assertThat(hojas.get("Vales rechazados"))
                .as("el encabezado, el vale y el total (AP-396)")
                .hasSize(3);
        assertThat(hojas.get("Vales rechazados").getLast().getFirst()).isEqualTo("Total");
        assertThat(hojas.get("Vales rechazados").getLast().get(5))
                .as("con un solo vale, su valor")
                .isEqualTo(hojas.get("Vales rechazados").get(1).get(5));
        assertThat(hojas.get("Vales rechazados").get(0).subList(6, 8))
                .containsExactly("Causal", "Descripción de la causal");
        assertThat(hojas.get("Vales rechazados").get(1).subList(6, 8))
                .as("la causal y su descripción en el catálogo del pack de Diners (CA-035-02; AP-280)")
                .containsExactly("1", "PRODUCTO ESPECIAL");
        assertThat(hojas.get("Filas con observaciones")).hasSize(2);
        assertThat(hojas.get("Filas con observaciones").get(1))
                .contains(DC, String.valueOf(preparado.lineaObservada()), "Observada");
        assertThat(hojas.get("Archivos rechazados"))
                .as("el roto, recibido al día siguiente del cierre; no el deshabilitado ni el de fuera de la semana")
                .hasSize(2);
        assertThat(hojas.get("Archivos rechazados").get(1).getFirst())
                .isEqualTo(jdbc.queryForObject(
                        "SELECT nombre_original FROM archivos_ingestados WHERE id = ?", String.class, roto));
        assertThat(hojas.get("Acreditaciones").stream().skip(1).map(List::getLast))
                .contains("Con diferencia", "Sin acreditación")
                .doesNotContain("Varias acreditaciones");
        assertThat(hojas.values().stream().flatMap(List::stream).flatMap(List::stream))
                .as("ningún dato de AX ni de caja: ni asientos, ni cuentas, ni perfiles (D-T3)")
                .noneMatch(celda -> celda != null
                        && (celda.contains("AS-SINT")
                                || celda.contains("CXC-SINTETICA")
                                || celda.contains("TARJETAS DINERS")));

        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM auditoria WHERE accion = 'EXPORTABLE_DESCARGADO' AND tabla = 'cortes'"
                                + " AND registro_id = ? AND contexto->>'reporte' = 'banco'",
                        Integer.class,
                        corte))
                .isOne();
        mvc.perform(get(reporte(corte)).with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isForbidden());
        mvc.perform(get(reporte(999_999_999L)).with(UsuariosDePrueba.sesion(usuarios, "CONTADORA")))
                .andExpect(status().isNotFound());
    }

    private record Preparado(Escenario escenario, long dc, int lineaObservada) {}

    /**
     * La entrega sintética con un dato fuera de la cabecera en una fila de detalle de DC, conciliada con su reporte y con
     * el estado de cuenta sintético.
     */
    private Preparado preparar() throws IOException {
        LocalDate fechaCorte = ArchivosSinteticos.nuevoCorte();
        long semilla = ArchivosSinteticos.nuevaSemilla();
        Path packs = Path.of(ConfiguracionDePrueba.RUTA_PACKS);
        Map<String, byte[]> exceles =
                new LinkedHashMap<>(GeneradorDeSinteticos.excelesDeLaEntrega(packs, fechaCorte, semilla));
        int[] linea = new int[1];
        exceles.put(DC, conDatoSuelto(exceles.get(DC), linea));
        EscenarioDeConciliacion escenarios = escenarios();
        long zip = escenarios.recibirEntrega(zip(exceles));
        long reporte = escenarios.cargarReporte(
                "reporte-bc.xlsx", GeneradorDeSinteticos.reporteBcDeLaEntrega(packs, fechaCorte, semilla));
        Escenario escenario = new Escenario(zip, reporte, escenarios.corteDe(zip), fechaCorte, semilla);
        escenarios.conciliar(escenario.corteId(), ESPERA);
        escenarios.cargarEstadoDeCuenta(escenario);
        long dc = jdbc.queryForObject(
                "SELECT id FROM archivos_ingestados WHERE archivo_padre_id = ? AND nombre_original = ?",
                Long.class,
                zip,
                DC);
        return new Preparado(escenario, dc, linea[0]);
    }

    /**
     * Pone un dato en la columna siguiente a la cabecera de la primera fila de detalle (tipo 2) que el liquidador no
     * rechazó: el vale rechazado tiene que seguir en el reporte.
     */
    private static byte[] conDatoSuelto(byte[] libro, int[] linea) throws IOException {
        try (Workbook excel = new HSSFWorkbook(new ByteArrayInputStream(libro));
                ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            Sheet hoja = excel.getSheetAt(0);
            Row cabecera = hoja.getRow(0);
            int tipo = -1;
            int causal = -1;
            for (Cell celda : cabecera) {
                if ("EUN5NU".equals(celda.getStringCellValue())) {
                    tipo = celda.getColumnIndex();
                } else if ("EUUCVL".equals(celda.getStringCellValue())) {
                    causal = celda.getColumnIndex();
                }
            }
            DataFormatter formato = new DataFormatter();
            for (int numero = 1; numero <= hoja.getLastRowNum(); numero++) {
                Row fila = hoja.getRow(numero);
                if (fila != null
                        && "2"
                                .equals(formato.formatCellValue(fila.getCell(tipo))
                                        .trim())
                        && sinCausal(formato.formatCellValue(fila.getCell(causal)))) {
                    fila.createCell(cabecera.getLastCellNum()).setCellValue(DATO_SUELTO);
                    linea[0] = numero + 1;
                    break;
                }
            }
            excel.write(salida);
            return salida.toByteArray();
        }
    }

    /** Pone en EUOENU del primer registro de inicio (tipo 1) un número que no es una fecha AAAAMMDD. */
    private static byte[] conFechaDePagoQueNoEsFecha(byte[] libro, int[] linea) throws IOException {
        try (Workbook excel = new HSSFWorkbook(new ByteArrayInputStream(libro));
                ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            Sheet hoja = excel.getSheetAt(0);
            int tipo = -1;
            int fecha = -1;
            for (Cell celda : hoja.getRow(0)) {
                if ("EUN5NU".equals(celda.getStringCellValue())) {
                    tipo = celda.getColumnIndex();
                } else if ("EUOENU".equals(celda.getStringCellValue())) {
                    fecha = celda.getColumnIndex();
                }
            }
            DataFormatter formato = new DataFormatter();
            for (int numero = 1; numero <= hoja.getLastRowNum(); numero++) {
                Row fila = hoja.getRow(numero);
                if (fila != null
                        && "1"
                                .equals(formato.formatCellValue(fila.getCell(tipo))
                                        .trim())) {
                    fila.getCell(fecha).setCellValue(FECHA_QUE_NO_ES_FECHA);
                    linea[0] = numero + 1;
                    break;
                }
            }
            excel.write(salida);
            return salida.toByteArray();
        }
    }

    private static boolean sinCausal(String causal) {
        return causal.isBlank() || causal.trim().matches("0+([.,]0+)?");
    }

    /** El reporte sintético de la entrega con una partida sin lote: queda observada. */
    private long cargarReporteConUnaFilaSinLote(Escenario escenario) throws IOException {
        byte[] original = GeneradorDeSinteticos.reporteBcDeLaEntrega(
                Path.of(ConfiguracionDePrueba.RUTA_PACKS), escenario.fechaCorte(), escenario.semilla());
        try (Workbook libro = new XSSFWorkbook(new ByteArrayInputStream(original));
                ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            Sheet hoja = libro.getSheetAt(0);
            for (Cell celda : hoja.getRow(0)) {
                if ("Num. Lote".equals(celda.getStringCellValue())) {
                    hoja.getRow(1).getCell(celda.getColumnIndex()).setBlank();
                }
            }
            libro.write(salida);
            return escenarios().cargarReporte("reporte-bc-con-una-fila-sin-lote.xlsx", salida.toByteArray());
        }
    }

    /** Un archivo de liquidación de Diners que se rechaza, con su fecha de recepción en el día pedido. */
    private long rechazado(String nombre, byte[] contenido, LocalDate recibidoEl) {
        ResultadoRecepcion resultado = ingesta.recibir(new EntradaArchivo(
                nombre,
                OrigenArchivo.CARGA_MANUAL,
                TipoInsumo.LIQUIDACION,
                EscenarioDeConciliacion.DINERS,
                usuariosConsulta.idDelSistema(),
                new ByteArrayInputStream(contenido)));
        long id = ((ResultadoRecepcion.Recibido) resultado).archivoId();
        assertThat(ingesta.validar(id)).isEqualTo(EstadoArchivo.RECHAZADO);
        jdbc.update(
                "UPDATE archivos_ingestados SET recibido_at = ? WHERE id = ?",
                recibidoEl.atTime(10, 0).atZone(ZoneId.of("America/Guayaquil")).toOffsetDateTime(),
                id);
        return id;
    }

    /** Un Excel sin las columnas del layout de Diners; la marca lo hace distinto de otro, para que no sea repetido. */
    private static byte[] libroSinElLayout(String marca) throws IOException {
        try (Workbook excel = new HSSFWorkbook();
                ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            excel.createSheet("Hoja").createRow(0).createCell(0).setCellValue("COLUMNA_DESCONOCIDA_" + marca);
            excel.write(salida);
            return salida.toByteArray();
        }
    }

    private static byte[] zip(Map<String, byte[]> miembros) throws IOException {
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(salida)) {
            for (Map.Entry<String, byte[]> miembro : miembros.entrySet()) {
                zip.putNextEntry(new ZipEntry(miembro.getKey()));
                zip.write(miembro.getValue());
                zip.closeEntry();
            }
        }
        return salida.toByteArray();
    }

    /** Cada hoja del Excel, con sus filas como texto. */
    private static Map<String, List<List<String>>> hojas(byte[] libro) throws IOException {
        Map<String, List<List<String>>> hojas = new LinkedHashMap<>();
        DataFormatter formato = new DataFormatter();
        try (Workbook excel = new XSSFWorkbook(new ByteArrayInputStream(libro))) {
            for (Sheet hoja : excel) {
                List<List<String>> filas = new ArrayList<>();
                for (Row fila : hoja) {
                    List<String> celdas = new ArrayList<>();
                    for (int columna = 0; columna < fila.getLastCellNum(); columna++) {
                        celdas.add(formato.formatCellValue(fila.getCell(columna)));
                    }
                    filas.add(celdas);
                }
                hojas.put(hoja.getSheetName(), filas);
            }
        }
        return hojas;
    }

    private EscenarioDeConciliacion escenarios() {
        return new EscenarioDeConciliacion(ingesta, corridas, usuariosConsulta, jdbc);
    }

    private static String reporte(long corte) {
        return "/api/v1/cortes/" + corte + "/reporte-banco.xlsx";
    }
}
