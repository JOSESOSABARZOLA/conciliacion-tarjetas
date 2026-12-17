package com.veris.conciliacion.batch.excel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.veris.conciliacion.batch.excel.LibroDeSalida.ColorDeColumna;
import com.veris.conciliacion.batch.excel.LibroDeSalida.Hoja;
import com.veris.conciliacion.batch.excel.LibroDeSalida.Presentacion;
import com.veris.conciliacion.batch.excel.LibroDeSalida.TipoDeColumna;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Libro de salida: importes como números exactos (AP-286, D-L1)")
class LibroDeSalidaTest {

    private static final List<TipoDeColumna> TIPOS =
            List.of(TipoDeColumna.TEXTO, TipoDeColumna.IMPORTE, TipoDeColumna.ENTERO);

    @Test
    @DisplayName(
            "CP-041-01-10 Un importe se escribe como número con dos decimales a la vista y, releído, es exactamente"
                    + " el del sistema; un conteo, como entero; lo que no es un número exacto queda como texto, tal como llegó")
    void importesExactos() throws IOException {
        List<List<String>> filas = List.of(
                Arrays.asList("0012", "1234.56", "3"),
                Arrays.asList("A", "999999999999.99", "0"),
                Arrays.asList("B", "-0.01", null),
                Arrays.asList("C", "1234567890123456.78", "2.5"),
                Arrays.asList("D", "1,234.56", "tres"));

        Sheet hoja = releer(new Hoja("Importes", List.of("Texto", "Importe", "Cantidad"), filas, TIPOS));

        assertThat(texto(hoja, 1, 0))
                .as("un código con ceros a la izquierda sigue siendo texto")
                .isEqualTo("0012");
        assertThat(importe(hoja, 1)).isEqualByComparingTo("1234.56");
        assertThat(hoja.getRow(1).getCell(1).getCellStyle().getDataFormatString())
                .isEqualTo("#,##0.00");
        assertThat(hoja.getRow(1).getCell(2).getNumericCellValue()).isEqualTo(3);
        assertThat(importe(hoja, 2))
                .as("el mayor importe del sistema, NUMERIC(14,2)")
                .isEqualByComparingTo("999999999999.99");
        assertThat(importe(hoja, 3)).isEqualByComparingTo("-0.01");
        assertThat(hoja.getRow(3).getCell(2)).as("un nulo es una celda vacía").isNull();
        assertThat(texto(hoja, 4, 1))
                .as("con más de 15 cifras un double no lo conserva")
                .isEqualTo("1234567890123456.78");
        assertThat(texto(hoja, 4, 2))
                .as("un conteo con decimales no es un conteo")
                .isEqualTo("2.5");
        assertThat(texto(hoja, 5, 1)).isEqualTo("1,234.56");
        assertThat(texto(hoja, 5, 2)).isEqualTo("tres");
    }

    @Test
    @DisplayName("AP-401 Una fecha se escribe como fecha de Excel; lo que no lo es queda como texto, tal como llegó")
    void fechas() throws IOException {
        Sheet hoja = releer(new Hoja(
                "Fechas",
                List.of("Fecha"),
                List.of(List.of("2026-11-10"), List.of("10/11/2026"), Arrays.asList((String) null)),
                List.of(TipoDeColumna.FECHA)));

        assertThat(hoja.getRow(1).getCell(0).getLocalDateTimeCellValue().toLocalDate())
                .isEqualTo(LocalDate.of(2026, 11, 10));
        assertThat(hoja.getRow(1).getCell(0).getCellStyle().getDataFormatString())
                .isEqualTo("yyyy-mm-dd");
        assertThat(texto(hoja, 2, 0)).isEqualTo("10/11/2026");
        assertThat(hoja.getRow(3).getCell(0)).isNull();
    }

    @Test
    @DisplayName(
            "CP-041-01-10 Dos mil importes al azar de hasta 12 cifras enteras, releídos, son exactamente los mismos al"
                    + " centavo")
    void milesDeImportesAlCentavo() throws IOException {
        Random azar = new Random(286);
        List<BigDecimal> importes = new ArrayList<>();
        List<List<String>> filas = new ArrayList<>();
        for (int n = 0; n < 2000; n++) {
            BigDecimal importe = BigDecimal.valueOf(azar.nextLong(-99_999_999_999_999L, 100_000_000_000_000L), 2);
            importes.add(importe);
            filas.add(Arrays.asList("x", importe.toPlainString(), "1"));
        }

        Sheet hoja = releer(new Hoja("Importes", List.of("Texto", "Importe", "Cantidad"), filas, TIPOS));

        for (int n = 0; n < importes.size(); n++) {
            assertThat(importe(hoja, n + 1)).isEqualTo(importes.get(n));
        }
    }

    @Test
    @DisplayName("CP-041-01-10 Una hoja de solo texto no cambia: los importes siguen siendo texto (los demás Excel)")
    void hojaDeTexto() throws IOException {
        Sheet hoja = releer(new Hoja("Texto", List.of("Valor"), List.of(List.of("1234.56"))));

        assertThat(hoja.getRow(1).getCell(0).getCellType()).isEqualTo(CellType.STRING);
        assertThat(texto(hoja, 1, 0)).isEqualTo("1234.56");
        assertThat(texto(hoja, 0, 0)).isEqualTo("Valor");
        assertThat(hoja.getPaneInformation())
                .as("los libros que no lo piden no cambian (AP-396)")
                .isNull();
        assertThat(hoja.getColumnWidth(0)).isEqualTo(22 * 256);
    }

    @Test
    @DisplayName(
            "AP-396 Una lista con total deja fijo el encabezado, filtra solo sus filas, ajusta los anchos y suma al"
                    + " centavo cada columna de importes, sin contar las celdas vacías y sin fórmulas")
    void listaConTotal() throws IOException {
        List<List<String>> filas = List.of(
                Arrays.asList("0012", "1234.56", "7"), Arrays.asList("B", null, "8"), Arrays.asList("C", "-0.01", "9"));

        Sheet hoja = releer(
                new Hoja("Lista", List.of("Texto", "Importe", "Fila"), filas, TIPOS, Presentacion.LISTA_CON_TOTAL));

        assertThat(hoja.getPaneInformation().isFreezePane()).isTrue();
        assertThat(hoja.getPaneInformation().getHorizontalSplitPosition()).isEqualTo((short) 1);
        assertThat(((XSSFSheet) hoja).getCTWorksheet().getAutoFilter().getRef())
                .as("el total queda fuera del filtro: al ordenar sigue al final")
                .isEqualTo("A1:C4");
        assertThat(hoja.getLastRowNum()).isEqualTo(4);
        assertThat(texto(hoja, 4, 0)).isEqualTo("Total");
        assertThat(importe(hoja, 4)).isEqualByComparingTo("1234.55");
        assertThat(hoja.getRow(4).getCell(2).getCellType())
                .as("un número de fila no se suma")
                .isEqualTo(CellType.BLANK);
        assertThat(texto(hoja, 1, 0)).isEqualTo("0012");
        assertThat(hoja.getColumnWidth(0)).isLessThan(22 * 256);
    }

    @Test
    @DisplayName("AP-396 Una lista vacía no lleva total, una lista sin total no lo lleva y una ficha no lleva filtro")
    void otrasPresentaciones() throws IOException {
        List<String> encabezados = List.of("Texto", "Importe", "Fila");
        List<List<String>> filas = List.of(List.of("A", "1.00", "1"));

        assertThat(releer(new Hoja("Vacía", encabezados, List.of(), TIPOS, Presentacion.LISTA_CON_TOTAL))
                        .getLastRowNum())
                .isZero();
        assertThat(releer(new Hoja("Lista", encabezados, filas, TIPOS, Presentacion.LISTA))
                        .getLastRowNum())
                .isEqualTo(1);
        Sheet ficha = releer(new Hoja("Ficha", encabezados, filas, TIPOS, Presentacion.FICHA));
        assertThat(ficha.getPaneInformation().isFreezePane()).isTrue();
        assertThat(((XSSFSheet) ficha).getCTWorksheet().isSetAutoFilter()).isFalse();
    }

    @Test
    @DisplayName("AP-398 Una columna con color lo lleva en el encabezado y en todas sus celdas, también las vacías, sin"
            + " cambiar su valor ni su formato; las demás no cambian")
    void columnasConColor() throws IOException {
        List<List<String>> filas = List.of(Arrays.asList("A", "1234.56", "1"), Arrays.asList("B", null, "2"));

        Sheet hoja = releer(new Hoja(
                "Color",
                List.of("Texto", "Importe", "Cantidad"),
                filas,
                TIPOS,
                Presentacion.SIMPLE,
                Map.of("Importe", ColorDeColumna.VERDE_CLARO)));

        for (int fila = 0; fila <= 2; fila++) {
            assertThat(hoja.getRow(fila).getCell(1).getCellStyle().getFillForegroundColor())
                    .isEqualTo(IndexedColors.LIGHT_GREEN.getIndex());
            assertThat(hoja.getRow(fila).getCell(0).getCellStyle().getFillPattern())
                    .isEqualTo(FillPatternType.NO_FILL);
        }
        assertThat(importe(hoja, 1)).isEqualByComparingTo("1234.56");
        assertThat(hoja.getRow(1).getCell(1).getCellStyle().getDataFormatString())
                .isEqualTo("#,##0.00");
        assertThat(hoja.getRow(2).getCell(1).getCellType()).isEqualTo(CellType.BLANK);
    }

    @Test
    @DisplayName("CP-041-01-10 Una hoja necesita un tipo por encabezado")
    void unTipoPorEncabezado() {
        assertThatThrownBy(() -> new Hoja("Mal", List.of("Uno", "Dos"), List.of(), List.of(TipoDeColumna.TEXTO)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static Sheet releer(Hoja hoja) throws IOException {
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        LibroDeSalida.escribir(List.of(hoja), salida);
        // En memoria: se deja abierto para leer sus celdas en la prueba
        return new XSSFWorkbook(new ByteArrayInputStream(salida.toByteArray())).getSheetAt(0);
    }

    /** El importe de la celda tal como lo guarda Excel, llevado a dos decimales sin redondear: falla si no es exacto. */
    private static BigDecimal importe(Sheet hoja, int fila) {
        Cell celda = hoja.getRow(fila).getCell(1);
        assertThat(celda.getCellType()).isEqualTo(CellType.NUMERIC);
        return BigDecimal.valueOf(celda.getNumericCellValue()).setScale(2, RoundingMode.UNNECESSARY);
    }

    private static String texto(Sheet hoja, int fila, int columna) {
        Row renglon = hoja.getRow(fila);
        Cell celda = renglon.getCell(columna);
        assertThat(celda.getCellType()).isEqualTo(CellType.STRING);
        return celda.getStringCellValue();
    }
}
