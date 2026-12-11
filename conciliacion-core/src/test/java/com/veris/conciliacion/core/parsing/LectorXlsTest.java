package com.veris.conciliacion.core.parsing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.veris.conciliacion.core.pack.LayoutDelPack.ArchivoDelLayout;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** La lectura de un Excel 97-2003 no confiable (DEC-014; SEC-052, SEC-053). */
@DisplayName("Lector de Excel 97-2003 (DEC-014)")
class LectorXlsTest {

    private static final ArchivoDelLayout CON_CABECERA =
            new ArchivoDelLayout("xls", Optional.empty(), Optional.of(0), 2, true, List.of());
    private static final int FILAS_MAXIMAS = 100;

    @Test
    @DisplayName("AP-188 Los números se leen como los muestra Excel: sin «.0», sin coma flotante y con sus decimales")
    void numerosComoTexto() {
        HojaLeida hoja = leer(List.of(
                List.of("TIPO", "VOUCHER", "VALOR"),
                List.of(2, 4521, new BigDecimal("12.50")),
                List.of(3, 8, "texto")));

        assertThat(hoja.cabecera()).containsExactly("TIPO", "VOUCHER", "VALOR");
        assertThat(hoja.filas().get(0).celdas()).containsExactly("2", "4521", "12.5");
        assertThat(hoja.filas().get(0).linea()).isEqualTo(2);
        assertThat(hoja.filas().get(1).celda(2)).isEqualTo("texto");
        assertThat(hoja.filas().get(1).celda(9)).isEmpty();
    }

    @Test
    @DisplayName("AP-188 Las filas vacías no son registros")
    void filasVacias() {
        HojaLeida hoja = leer(List.of(List.of("A"), List.of(1), List.of(""), List.of(2)));

        assertThat(hoja.filas()).extracting(HojaLeida.Fila::linea).containsExactly(2, 4);
    }

    @Test
    @DisplayName("CP-SEC052-1 Una fórmula rechaza el archivo")
    void formulas() {
        assertThatThrownBy(() -> leer(List.of(List.of("A", "B"), List.of(1, new ExcelDePrueba.Formula("A2*2")))))
                .isInstanceOf(LecturaNoValida.class)
                .hasMessageContaining("fórmula")
                .hasMessageContaining("SEC-052");
    }

    @Test
    @DisplayName("CP-SEC050-9 Una hoja con más filas que el máximo se rechaza")
    void demasiadasFilas() {
        List<List<Object>> filas = new java.util.ArrayList<>();
        for (int i = 0; i <= FILAS_MAXIMAS; i++) {
            filas.add(List.of(i));
        }

        assertThatThrownBy(() -> leer(filas))
                .isInstanceOf(LecturaNoValida.class)
                .hasMessageContaining("máximo es " + FILAS_MAXIMAS);
    }

    @Test
    @DisplayName("CP-SEC053-4 Un archivo que no es un Excel 97-2003 se rechaza con un motivo, sin detalles internos")
    void noEsExcel() {
        byte[] texto = "fecha;lote;valor".getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> LectorXls.leer(new ByteArrayInputStream(texto), CON_CABECERA, FILAS_MAXIMAS))
                .isInstanceOf(LecturaNoValida.class)
                .hasMessageContaining("No es un Excel 97-2003");
    }

    @Test
    @DisplayName("CP-015-03-2 Un layout que pide una hoja que el archivo no tiene rechaza el archivo")
    void hojaQueNoExiste() {
        ArchivoDelLayout segunda = new ArchivoDelLayout("xls", Optional.empty(), Optional.of(1), 2, true, List.of());
        byte[] libro = ExcelDePrueba.libro(List.of(List.of("A"), List.of(1)));

        assertThatThrownBy(() -> LectorXls.leer(new ByteArrayInputStream(libro), segunda, FILAS_MAXIMAS))
                .isInstanceOf(LecturaNoValida.class)
                .hasMessageContaining("hoja 2");
    }

    @Test
    @DisplayName("CP-015-03-7 La cabecera de un .xls se entrega antes de leer las filas: si se rechaza, no se leen")
    void cabeceraAntesQueLasFilas() {
        byte[] libro = ExcelDePrueba.libro(List.of(List.of("A", "B"), List.of(1, new ExcelDePrueba.Formula("A2*2"))));
        List<List<String>> recibidas = new java.util.ArrayList<>();

        // Si se leyeran las filas, la fórmula de la fila 2 rechazaría el archivo con otro motivo
        assertThatThrownBy(
                        () -> LectorXls.leer(new ByteArrayInputStream(libro), CON_CABECERA, FILAS_MAXIMAS, cabecera -> {
                            recibidas.add(cabecera);
                            throw new LecturaNoValida("Otra cabecera");
                        }))
                .isInstanceOf(LecturaNoValida.class)
                .hasMessage("Otra cabecera");
        assertThat(recibidas).containsExactly(List.of("A", "B"));
    }

    private static HojaLeida leer(List<List<Object>> filas) {
        return LectorXls.leer(new ByteArrayInputStream(ExcelDePrueba.libro(filas)), CON_CABECERA, FILAS_MAXIMAS);
    }
}
