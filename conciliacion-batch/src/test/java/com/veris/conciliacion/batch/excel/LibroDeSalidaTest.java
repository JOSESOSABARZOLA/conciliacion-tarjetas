package com.veris.conciliacion.batch.excel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.veris.conciliacion.batch.excel.LibroDeSalida.Hoja;
import com.veris.conciliacion.batch.excel.LibroDeSalida.TipoDeColumna;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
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
