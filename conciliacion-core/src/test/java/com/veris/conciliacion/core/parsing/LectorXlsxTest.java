package com.veris.conciliacion.core.parsing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.veris.conciliacion.core.pack.LayoutDelPack.ArchivoDelLayout;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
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
    @DisplayName("CP-SEC052-2 Una fórmula rechaza el .xlsx, como la fila de totales del reporte de AX")
    void formulas() throws IOException {
        byte[] libro = libro(hoja -> {
            fila(hoja, 0, "Importe para liquidar");
            hoja.createRow(1).createCell(0).setCellValue(10);
            hoja.createRow(2).createCell(0).setCellFormula("SUM(A2:A2)");
        });

        assertThatThrownBy(() -> LectorXlsx.leer(new ByteArrayInputStream(libro), CON_CABECERA, 10, LIMITES))
                .isInstanceOf(LecturaNoValida.class)
                .hasMessageContaining("fórmula");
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
    @DisplayName("CP-SEC050-11 Un .xlsx que se descomprime mucho más de lo permitido se rechaza")
    void bombaDeDescompresion() throws IOException {
        String relleno = " ".repeat(3 * 1024 * 1024);
        byte[] bomba = conHoja(
                libro(hoja -> fila(hoja, 0, "Num. Lote")), xml -> xml.replace("<sheetData>", "<sheetData>" + relleno));

        assertThatThrownBy(() -> LectorXlsx.leer(new ByteArrayInputStream(bomba), CON_CABECERA, 10, LIMITES))
                .isInstanceOf(LecturaNoValida.class);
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
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        try (ZipInputStream entrada = new ZipInputStream(new ByteArrayInputStream(libro));
                ZipOutputStream zip = new ZipOutputStream(salida)) {
            for (ZipEntry entrada0 = entrada.getNextEntry(); entrada0 != null; entrada0 = entrada.getNextEntry()) {
                byte[] parte = entrada.readAllBytes();
                if (entrada0.getName().equals(HOJA)) {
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
