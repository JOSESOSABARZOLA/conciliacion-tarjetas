package com.veris.conciliacion.core.parsing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.veris.conciliacion.core.pack.LayoutDelPack.ArchivoDelLayout;
import com.veris.conciliacion.core.parsing.ResultadoNormalizacion.Anotacion;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.function.UnaryOperator;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FormulaError;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Lector de Excel 2007+ (DEC-014, AP-218)")
class LectorXlsxTest {

    private static final ArchivoDelLayout CON_CABECERA =
            new ArchivoDelLayout("xlsx", Optional.empty(), Optional.empty(), 2, true, List.of());
    private static final LectorXlsx.Limites LIMITES = new LectorXlsx.Limites(4L * 1024 * 1024, 100);
    private static final String HOJA = "xl/worksheets/sheet1.xml";

    @Test
    @DisplayName(
            "AP-218 Lee la cabecera y las filas como texto: importes con sus decimales, ceros a la izquierda y fechas")
    void comoTexto() throws IOException {
        byte[] libro = libro(hoja -> {
            fila(hoja, 0, "Num. Lote", "Num. Voucher", "Importe para liquidar", "Fecha de vencimiento");
            Row datos = hoja.createRow(1);
            datos.createCell(0).setCellValue("000123");
            datos.createCell(1).setCellValue("4567");
            datos.createCell(2).setCellValue(new BigDecimal("1234.5").doubleValue());
            datos.createCell(3).setCellValue(LocalDate.of(2026, 11, 30));
            datos.getCell(3).setCellStyle(fecha(hoja.getWorkbook()));
        });

        HojaLeida leida = LectorXlsx.leer(new ByteArrayInputStream(libro), CON_CABECERA, 10, LIMITES);

        assertThat(leida.cabecera())
                .containsExactly("Num. Lote", "Num. Voucher", "Importe para liquidar", "Fecha de vencimiento");
        assertThat(leida.filas())
                .singleElement()
                .satisfies(fila -> assertThat(fila.celdas()).containsExactly("000123", "4567", "1234.5", "2026-11-30"));
    }

    @Test
    @DisplayName("AP-218 Los números salen como los muestra Excel, sin pasar por coma flotante del código (R-09)")
    void numeros() throws IOException {
        byte[] libro = libro(hoja -> {
            fila(hoja, 0, "a", "b", "c", "d", "e");
            Row datos = hoja.createRow(1);
            datos.createCell(0).setCellValue(10);
            datos.createCell(1).setCellValue(new BigDecimal("0.1").doubleValue());
            datos.createCell(2).setCellValue(new BigDecimal("12345678901").doubleValue());
            datos.createCell(3).setCellValue(new BigDecimal("1234.56").doubleValue());
            datos.createCell(4).setCellValue(20261117);
        });

        HojaLeida leida = LectorXlsx.leer(new ByteArrayInputStream(libro), CON_CABECERA, 10, LIMITES);

        assertThat(leida.filas().getFirst().celdas())
                .containsExactly("10", "0.1", "12345678901", "1234.56", "20261117");
    }

    @Test
    @DisplayName("AP-218 Una celda que falta en medio queda vacía en su posición, y un booleano sale como texto")
    void huecosYBooleanos() throws IOException {
        byte[] libro = libro(hoja -> {
            fila(hoja, 0, "a", "b", "c", "d");
            Row datos = hoja.createRow(1);
            datos.createCell(0).setCellValue("uno");
            datos.createCell(2).setCellValue(true);
            datos.createCell(3).setBlank();
        });

        HojaLeida leida = LectorXlsx.leer(new ByteArrayInputStream(libro), CON_CABECERA, 10, LIMITES);

        assertThat(leida.filas().getFirst().celdas()).containsExactly("uno", "", "true", "");
    }

    @Test
    @DisplayName("AP-218 Las filas vacías se saltan y cada fila conserva su número en la hoja")
    void filasVaciasYNumeroDeLinea() throws IOException {
        byte[] libro = libro(hoja -> {
            fila(hoja, 0, "a");
            fila(hoja, 1, "segunda");
            hoja.createRow(2).createCell(0).setBlank();
            fila(hoja, 4, "quinta");
        });

        HojaLeida leida = LectorXlsx.leer(new ByteArrayInputStream(libro), CON_CABECERA, 10, LIMITES);

        assertThat(leida.filas()).extracting(HojaLeida.Fila::linea).containsExactly(2, 5);
        assertThat(leida.filas()).extracting(fila -> fila.celda(0)).containsExactly("segunda", "quinta");
    }

    @Test
    @DisplayName(
            "AP-218 Sin cabecera, la primera fila ya es de datos; con una fila de datos más abajo, lo de arriba no se lee")
    void sinCabeceraYDatosMasAbajo() throws IOException {
        byte[] libro = libro(hoja -> {
            fila(hoja, 0, "título que no es cabecera");
            fila(hoja, 1, "a", "b");
            fila(hoja, 2, "1", "2");
        });
        ArchivoDelLayout sinCabecera =
                new ArchivoDelLayout("xlsx", Optional.empty(), Optional.empty(), 1, false, List.of());
        ArchivoDelLayout desdeLaTercera =
                new ArchivoDelLayout("xlsx", Optional.empty(), Optional.empty(), 3, true, List.of());

        HojaLeida todo = LectorXlsx.leer(new ByteArrayInputStream(libro), sinCabecera, 10, LIMITES);
        HojaLeida abajo = LectorXlsx.leer(new ByteArrayInputStream(libro), desdeLaTercera, 10, LIMITES);

        assertThat(todo.cabecera()).isEmpty();
        assertThat(todo.filas()).hasSize(3);
        assertThat(abajo.cabecera()).containsExactly("a", "b");
        assertThat(abajo.filas()).singleElement().satisfies(fila -> {
            assertThat(fila.linea()).isEqualTo(3);
            assertThat(fila.celdas()).containsExactly("1", "2");
        });
    }

    @Test
    @DisplayName("AP-218 El texto escrito dentro de la celda, sin tabla de textos, se lee igual")
    void textoEnLinea() throws IOException {
        byte[] libro;
        try (SXSSFWorkbook enFlujo = new SXSSFWorkbook();
                ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            Sheet hoja = enFlujo.createSheet("Hoja1");
            fila(hoja, 0, "Num. Lote", "Texto");
            fila(hoja, 1, "000123", "con <signos> & espacios ");
            enFlujo.write(salida);
            libro = salida.toByteArray();
        }

        HojaLeida leida = LectorXlsx.leer(new ByteArrayInputStream(libro), CON_CABECERA, 10, LIMITES);

        assertThat(leida.cabecera()).containsExactly("Num. Lote", "Texto");
        assertThat(leida.filas().getFirst().celdas()).containsExactly("000123", "con <signos> & espacios ");
    }

    @Test
    @DisplayName("AP-218 Una fecha de un libro con base 1904 se lee con esa base")
    void fechaConBase1904() throws IOException {
        byte[] libro = libro(hoja -> {
            fila(hoja, 0, "Fecha de vencimiento");
            Row datos = hoja.createRow(1);
            datos.createCell(0).setCellValue(LocalDate.of(2026, 11, 30));
            datos.getCell(0).setCellStyle(fecha(hoja.getWorkbook()));
        });
        byte[] base1904 = conParte(
                libro,
                "xl/workbook.xml",
                xml -> xml.contains("date1904=")
                        ? xml.replaceFirst("date1904=\"[a-z0-9]+\"", "date1904=\"1\"")
                        : xml.replaceFirst("<workbookPr", "<workbookPr date1904=\"1\""));

        HojaLeida leida = LectorXlsx.leer(new ByteArrayInputStream(base1904), CON_CABECERA, 10, LIMITES);

        assertThat(leida.filas().getFirst().celdas())
                .as("el mismo número de serie cae 1.462 días después")
                .containsExactly(LocalDate.of(2026, 11, 30).plusDays(1462).toString());
    }

    @Test
    @DisplayName("AP-218 El layout elige la hoja; si no la da, el libro debe tener una sola")
    void hojas() throws IOException {
        byte[] libro = dosHojas();

        assertThat(LectorXlsx.leer(new ByteArrayInputStream(libro), hoja(1), 10, LIMITES)
                        .filas()
                        .getFirst()
                        .celda(0))
                .isEqualTo("Dos");
        assertThatThrownBy(() -> LectorXlsx.leer(new ByteArrayInputStream(libro), hoja(2), 10, LIMITES))
                .isInstanceOf(LecturaNoValida.class)
                .hasMessage("El layout pide la hoja 3 y el archivo tiene 2");
        assertThatThrownBy(() -> LectorXlsx.leer(new ByteArrayInputStream(libro), hoja(null), 10, LIMITES))
                .isInstanceOf(LecturaNoValida.class)
                .hasMessage("El layout no dice qué hoja leer y el archivo tiene 2");
    }

    @Test
    @DisplayName("CP-SEC052-3 Una celda con error rechaza el .xlsx, y dice dónde está")
    void celdaConError() throws IOException {
        byte[] libro = libro(hoja -> {
            fila(hoja, 0, "a", "b");
            Row datos = hoja.createRow(1);
            datos.createCell(0).setCellValue("uno");
            datos.createCell(1).setCellErrorValue(FormulaError.DIV0.getCode());
        });

        assertThatThrownBy(() -> LectorXlsx.leer(new ByteArrayInputStream(libro), CON_CABECERA, 10, LIMITES))
                .isInstanceOf(LecturaNoValida.class)
                .hasMessage("Hay una celda con error en la fila 2, columna 2");
    }

    @Test
    @DisplayName("CP-SEC052-2 Una fórmula rechaza el .xlsx, como la fila de totales del reporte de AX")
    void formulas() throws IOException {
        byte[] libro = libro(hoja -> {
            fila(hoja, 0, "Importe para liquidar");
            hoja.createRow(1).createCell(0).setCellValue(10);
            hoja.createRow(2).createCell(0).setCellFormula("SUM(A2:A2)");
        });

        assertThatThrownBy(() -> LectorXlsx.leer(new ByteArrayInputStream(libro), CON_CABECERA, 10, LIMITES))
                .isInstanceOf(LecturaNoValida.class)
                .hasMessage("Hay una fórmula en la fila 3, columna 1: no se admiten (SEC-052)");
    }

    @Test
    @DisplayName("AP-541 Con varias fórmulas y celdas con error se dicen todas, por fila, y no solo la primera")
    void variasCeldasNoAdmitidas() throws IOException {
        byte[] libro = libro(hoja -> {
            fila(hoja, 0, "a", "b");
            Row datos = hoja.createRow(1);
            datos.createCell(0).setCellFormula("1+1");
            datos.createCell(1).setCellErrorValue(FormulaError.DIV0.getCode());
            hoja.createRow(3).createCell(1).setCellFormula("1+1");
        });

        assertThatThrownBy(() -> LectorXlsx.leer(new ByteArrayInputStream(libro), CON_CABECERA, 10, LIMITES))
                .isInstanceOfSatisfying(LecturaNoValida.class, motivo -> {
                    assertThat(motivo).hasMessageStartingWith("Hay 3 celdas").hasMessageContaining("la fila 2");
                    assertThat(motivo.filas())
                            .containsExactly(
                                    new Anotacion(2, "Fórmula en la columna 1; Celda con error en la columna 2"),
                                    new Anotacion(4, "Fórmula en la columna 2"));
                });
    }

    @Test
    @DisplayName("CP-SEC050-10 Un .xlsx con más filas que el máximo se rechaza")
    void demasiadasFilas() throws IOException {
        byte[] libro = libro(hoja -> {
            for (int i = 0; i < 5; i++) {
                fila(hoja, i, "fila " + i);
            }
        });

        assertThatThrownBy(() -> LectorXlsx.leer(new ByteArrayInputStream(libro), CON_CABECERA, 4, LIMITES))
                .isInstanceOf(LecturaNoValida.class)
                .hasMessageContaining("máximo es 4");
    }

    @Test
    @DisplayName("CP-SEC051-3 Una hoja con una declaración de tipo de documento y una entidad externa se rechaza")
    void entidadExterna() throws IOException {
        byte[] malicioso = conHoja(
                libro(hoja -> fila(hoja, 0, "Num. Lote")),
                xml -> xml.replaceFirst(
                                "<worksheet",
                                "<!DOCTYPE worksheet [<!ENTITY externa SYSTEM \"file:///etc/hostname\">]><worksheet")
                        .replace("Num. Lote", "&externa;"));

        assertThatThrownBy(() -> LectorXlsx.leer(new ByteArrayInputStream(malicioso), CON_CABECERA, 10, LIMITES))
                .isInstanceOf(LecturaNoValida.class);
    }

    @Test
    @DisplayName(
            "CP-SEC050-11 Un .xlsx que se descomprime mucho más de lo permitido se rechaza, diciendo qué límite pasa")
    void bombaDeDescompresion() throws IOException {
        String relleno = " ".repeat(3 * 1024 * 1024);
        byte[] bomba = conHoja(
                libro(hoja -> fila(hoja, 0, "Num. Lote")), xml -> xml.replace("<sheetData>", "<sheetData>" + relleno));

        assertThatThrownBy(() -> LectorXlsx.leer(new ByteArrayInputStream(bomba), CON_CABECERA, 10, LIMITES))
                .isInstanceOf(LecturaNoValida.class)
                .hasMessage(
                        "Una parte del Excel crece más de 100 veces al descomprimirse y el máximo es 100 (DEC-014)");
    }

    @Test
    @DisplayName(
            "CP-SEC050-12 Un .xlsx con una parte más grande que el máximo descomprimido se rechaza, diciendo el máximo")
    void parteDemasiadoGrande() throws IOException {
        // Texto al azar, que se comprime poco: pasa el máximo de tamaño sin pasar el de la relación (AP-341)
        byte[] azar = new byte[3 * 1024 * 1024];
        new Random(1).nextBytes(azar);
        String relleno = "<!--" + HexFormat.of().formatHex(azar) + "-->";
        byte[] grande = conHoja(
                libro(hoja -> fila(hoja, 0, "Num. Lote")), xml -> xml.replace("<sheetData>", "<sheetData>" + relleno));

        assertThatThrownBy(() -> LectorXlsx.leer(new ByteArrayInputStream(grande), CON_CABECERA, 10, LIMITES))
                .isInstanceOf(LecturaNoValida.class)
                .hasMessage(
                        "Una parte del Excel ocupa más de 4194304 bytes descomprimida y el máximo es 4194304 (DEC-014)");
    }

    @Test
    @DisplayName("CP-SEC050-13 Un .xlsx con más partes que el máximo se rechaza, diciendo el máximo")
    void demasiadasPartes() throws IOException {
        byte[] muchas = conPartesDeMas(libro(hoja -> fila(hoja, 0, "Num. Lote")), 1_000);

        assertThatThrownBy(() -> LectorXlsx.leer(new ByteArrayInputStream(muchas), CON_CABECERA, 10, LIMITES))
                .isInstanceOf(LecturaNoValida.class)
                .hasMessage("El Excel trae más de 1000 partes y el máximo es 1000 (DEC-014)");
    }

    @Test
    @DisplayName("CP-015-03-6 La cabecera de un .xlsx se entrega en cuanto se lee: si se rechaza, las filas no se leen")
    void cabeceraAntesQueLasFilas() throws IOException {
        byte[] libro = libro(hoja -> {
            fila(hoja, 0, "Num. Lote", "Num. Voucher");
            fila(hoja, 1, "000123", "4567");
            hoja.createRow(2).createCell(0).setCellFormula("SUM(A2:A2)");
        });
        List<List<String>> recibidas = new ArrayList<>();

        // Si se leyeran las filas, la fórmula de la fila 3 rechazaría el archivo con otro motivo
        assertThatThrownBy(
                        () -> LectorXlsx.leer(new ByteArrayInputStream(libro), CON_CABECERA, 10, LIMITES, cabecera -> {
                            recibidas.add(cabecera);
                            throw new LecturaNoValida("Otra cabecera");
                        }))
                .isInstanceOf(LecturaNoValida.class)
                .hasMessage("Otra cabecera");
        assertThat(recibidas).containsExactly(List.of("Num. Lote", "Num. Voucher"));
    }

    @Test
    @DisplayName("CP-SEC053-5 Un Excel 97-2003 no se lee como .xlsx, diga lo que diga el layout")
    void noEsXlsx() throws IOException {
        byte[] xls;
        try (HSSFWorkbook libro = new HSSFWorkbook();
                ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            fila(libro.createSheet(), 0, "Num. Lote");
            libro.write(salida);
            xls = salida.toByteArray();
        }

        assertThatThrownBy(() -> LectorXlsx.leer(new ByteArrayInputStream(xls), CON_CABECERA, 10, LIMITES))
                .isInstanceOf(LecturaNoValida.class)
                .hasMessageStartingWith("No es un Excel 2007 o posterior");
    }

    private interface Contenido {
        void escribir(Sheet hoja);
    }

    private static ArchivoDelLayout hoja(Integer indice) {
        return new ArchivoDelLayout("xlsx", Optional.empty(), Optional.ofNullable(indice), 2, true, List.of());
    }

    /** Un libro con dos hojas: «Uno» y «Dos», cada una con su cabecera y una fila. */
    private static byte[] dosHojas() throws IOException {
        try (XSSFWorkbook libro = new XSSFWorkbook();
                ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            for (String nombre : List.of("Uno", "Dos")) {
                Sheet hoja = libro.createSheet(nombre);
                fila(hoja, 0, "Hoja");
                fila(hoja, 1, nombre);
            }
            libro.write(salida);
            return salida.toByteArray();
        }
    }

    private static byte[] libro(Contenido contenido) throws IOException {
        try (XSSFWorkbook libro = new XSSFWorkbook();
                ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            contenido.escribir(libro.createSheet("Hoja1"));
            libro.write(salida);
            return salida.toByteArray();
        }
    }

    private static void fila(Sheet hoja, int indice, String... textos) {
        Row fila = hoja.createRow(indice);
        for (int i = 0; i < textos.length; i++) {
            fila.createCell(i).setCellValue(textos[i]);
        }
    }

    private static CellStyle fecha(Workbook libro) {
        CellStyle estilo = libro.createCellStyle();
        estilo.setDataFormat(libro.getCreationHelper().createDataFormat().getFormat("dd/mm/yyyy"));
        return estilo;
    }

    /** El mismo libro con el XML de su primera hoja cambiado: así se fabrica un .xlsx malicioso. */
    private static byte[] conHoja(byte[] libro, UnaryOperator<String> cambio) throws IOException {
        return conParte(libro, HOJA, cambio);
    }

    /** El mismo libro con partes de relleno de más, que no son del libro. */
    private static byte[] conPartesDeMas(byte[] libro, int cuantas) throws IOException {
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        try (ZipInputStream entrada = new ZipInputStream(new ByteArrayInputStream(libro));
                ZipOutputStream zip = new ZipOutputStream(salida)) {
            for (ZipEntry parte = entrada.getNextEntry(); parte != null; parte = entrada.getNextEntry()) {
                zip.putNextEntry(new ZipEntry(parte.getName()));
                zip.write(entrada.readAllBytes());
                zip.closeEntry();
            }
            for (int i = 0; i < cuantas; i++) {
                zip.putNextEntry(new ZipEntry("relleno/parte" + i + ".xml"));
                zip.write("<a/>".getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return salida.toByteArray();
    }

    /** El mismo libro con el XML de una de sus partes cambiado. */
    private static byte[] conParte(byte[] libro, String parte0, UnaryOperator<String> cambio) throws IOException {
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        try (ZipInputStream entrada = new ZipInputStream(new ByteArrayInputStream(libro));
                ZipOutputStream zip = new ZipOutputStream(salida)) {
            for (ZipEntry entrada0 = entrada.getNextEntry(); entrada0 != null; entrada0 = entrada.getNextEntry()) {
                byte[] parte = entrada.readAllBytes();
                if (entrada0.getName().equals(parte0)) {
                    parte = cambio.apply(new String(parte, StandardCharsets.UTF_8))
                            .getBytes(StandardCharsets.UTF_8);
                }
                zip.putNextEntry(new ZipEntry(entrada0.getName()));
                zip.write(parte);
                zip.closeEntry();
            }
        }
        return salida.toByteArray();
    }
}
