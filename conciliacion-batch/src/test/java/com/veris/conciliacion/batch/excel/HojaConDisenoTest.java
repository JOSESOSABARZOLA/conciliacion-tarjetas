package com.veris.conciliacion.batch.excel;

import static org.assertj.core.api.Assertions.assertThat;

import com.veris.conciliacion.batch.excel.Diseno.Tono;
import com.veris.conciliacion.batch.excel.LibroDeSalida.ColorDeColumna;
import com.veris.conciliacion.batch.excel.LibroDeSalida.Hoja;
import com.veris.conciliacion.batch.excel.LibroDeSalida.Presentacion;
import com.veris.conciliacion.batch.excel.LibroDeSalida.TipoDeColumna;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import java.util.zip.ZipFile;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@DisplayName("Libro de salida con diseño: solo cambia la forma, con colores fijos y sin fórmulas (AP-400)")
class HojaConDisenoTest {

    private static final String AZUL = "276CF0";
    private static final List<String> ENCABEZADOS = List.of("Texto", "Importe", "Cantidad");
    private static final List<TipoDeColumna> TIPOS =
            List.of(TipoDeColumna.TEXTO, TipoDeColumna.IMPORTE, TipoDeColumna.ENTERO);
    private static final List<List<String>> FILAS = List.of(
            Arrays.asList("0012", "1234.56", "7"),
            Arrays.asList("B", null, "0"),
            Arrays.asList("C", "-0.01", "9"),
            Arrays.asList("Total", "1234.55", "16"));

    @Test
    @DisplayName("AP-400 El encabezado va en Arial blanca y negrita sobre azul oscuro, y el cuerpo en Arial 10; los"
            + " valores son los mismos y los formatos muestran «–» en el cero")
    void encabezadoYCuerpo() throws IOException {
        XSSFSheet hoja = releer(hoja(Diseno.con(AZUL)));

        XSSFCellStyle encabezado = estilo(hoja, 0, 0);
        assertThat(encabezado.getFont().getFontName()).isEqualTo("Arial");
        assertThat(encabezado.getFont().getBold()).isTrue();
        assertThat(encabezado.getFont().getXSSFColor().getARGBHex()).isEqualTo("FFFFFFFF");
        assertThat(fondo(hoja, 0, 0)).isEqualTo("05243F");
        assertThat(encabezado.getBorderBottom()).isEqualTo(BorderStyle.MEDIUM);
        assertThat(encabezado.getAlignment()).isEqualTo(HorizontalAlignment.CENTER);
        assertThat(encabezado.getWrapText()).isTrue();
        assertThat(hoja.getRow(0).getHeightInPoints()).isEqualTo(32);

        XSSFCellStyle cuerpo = estilo(hoja, 1, 1);
        assertThat(cuerpo.getFont().getFontName()).isEqualTo("Arial");
        assertThat(cuerpo.getFont().getFontHeightInPoints()).isEqualTo((short) 10);
        assertThat(cuerpo.getDataFormatString()).isEqualTo("#,##0.00;[Red]-#,##0.00;\"–\"");
        assertThat(estilo(hoja, 1, 2).getDataFormatString()).isEqualTo("#,##0;[Red]-#,##0;\"–\"");
        assertThat(hoja.getRow(1).getCell(0).getStringCellValue()).isEqualTo("0012");
        assertThat(hoja.getRow(1).getCell(1).getNumericCellValue())
                .satisfies(valor -> assertThat(BigDecimal.valueOf(valor)).isEqualByComparingTo("1234.56"));
        assertThat(hoja.getRow(2).getCell(1).getCellType()).isEqualTo(CellType.BLANK);
        assertThat(hoja.getRow(2).getCell(2).getNumericCellValue()).isZero();
    }

    @Test
    @DisplayName("AP-400 Con título, va en la primera fila, el subtítulo en la segunda, el encabezado en la cuarta y"
            + " los datos desde la quinta; el encabezado queda fijo y se repite al imprimir")
    void conTitulo() throws IOException {
        XSSFSheet hoja = releer(hoja(Diseno.con(AZUL)
                .titulo("Un título", "Un subtítulo")
                .conLineasEnLugarDeCuadricula()
                .enVertical()));

        assertThat(hoja.getRow(0).getCell(0).getStringCellValue()).isEqualTo("Un título");
        assertThat(estilo(hoja, 0, 0).getFont().getFontHeightInPoints()).isEqualTo((short) 16);
        assertThat(hoja.getRow(1).getCell(0).getStringCellValue()).isEqualTo("Un subtítulo");
        assertThat(hoja.getLastRowNum()).isEqualTo(7);
        assertThat((Object) hoja.getRow(2)).isNull();
        assertThat(hoja.getRow(3).getCell(0).getStringCellValue()).isEqualTo("Texto");
        assertThat(hoja.getRow(4).getCell(0).getStringCellValue()).isEqualTo("0012");
        assertThat(hoja.getPaneInformation().getHorizontalSplitPosition()).isEqualTo((short) 4);
        assertThat(hoja.getRepeatingRows().getFirstRow()).isEqualTo(3);
        assertThat(hoja.isDisplayGridlines()).isFalse();
        assertThat(hoja.getPrintSetup().getLandscape()).isFalse();
        assertThat(estilo(hoja, 4, 0).getBorderBottom()).isEqualTo(BorderStyle.THIN);
    }

    @Test
    @DisplayName("AP-400 El panel deja fijos el encabezado y las columnas pedidas, el filtro no incluye el total, y la"
            + " página se ajusta a una de ancho, en horizontal")
    void panelFiltroEImpresion() throws IOException {
        XSSFSheet fija =
                releer(hoja(Diseno.con(AZUL).columnasFijas(2).conFiltro().total(3)));

        assertThat(fija.getPaneInformation().isFreezePane()).isTrue();
        assertThat(fija.getPaneInformation().getVerticalSplitPosition()).isEqualTo((short) 2);
        assertThat(fija.getPaneInformation().getHorizontalSplitPosition()).isEqualTo((short) 1);
        assertThat(fija.getCTWorksheet().getAutoFilter().getRef())
                .as("al ordenar, el total sigue al final")
                .isEqualTo("A1:C4");
        assertThat(fija.getPrintSetup().getLandscape()).isTrue();
        assertThat(fija.getFitToPage()).isTrue();
        assertThat(fija.getPrintSetup().getFitWidth()).isEqualTo((short) 1);
        assertThat(fija.getPrintSetup().getFitHeight()).isZero();
        assertThat(fija.getTabColor().getARGBHex()).isEqualTo("FF" + AZUL);
        assertThat(fija.getWorkbook().getActiveSheetIndex()).isZero();
        assertThat(fija.isSelected()).isTrue();

        XSSFSheet sinColumnas = releer(hoja(Diseno.con(AZUL)));
        assertThat(sinColumnas.getPaneInformation().getVerticalSplitPosition()).isZero();
        assertThat(sinColumnas.getPaneInformation().getHorizontalSplitPosition())
                .isEqualTo((short) 1);
        assertThat(sinColumnas.getCTWorksheet().isSetAutoFilter()).isFalse();
    }

    @Test
    @DisplayName("AP-400 Una hoja sin filas queda con su encabezado y su filtro")
    void sinFilas() throws IOException {
        XSSFSheet hoja = releer(new Hoja("Vacía", ENCABEZADOS, List.of(), TIPOS)
                .con(Diseno.con(AZUL).conFiltro().listo()));

        assertThat(hoja.getLastRowNum()).isZero();
        assertThat(fondo(hoja, 0, 2)).isEqualTo("05243F");
        assertThat(hoja.getCTWorksheet().getAutoFilter().getRef()).isEqualTo("A1:C1");
    }

    @Test
    @DisplayName("AP-400 La cebra va solo en las filas pares de datos; el total lleva su fondo y su borde doble, y"
            + " ninguna celda con tono lleva cebra")
    void cebraTotalYTonos() throws IOException {
        XSSFSheet hoja = releer(hoja(Diseno.con(AZUL)
                .conCebra()
                .total(3)
                .centradas("Texto")
                .totalALaIzquierda()
                .tinte(2, Tono.APAGADO.normal())
                .tinte(2, 1, Tono.ERROR.enNegrita())
                .tinte(0, 2, Tono.EXITO.soloTexto())
                .marca(1, Tono.AVISO)));

        assertThat(fondo(hoja, 1, 0)).as("la fila 2 de Excel").isEqualTo("F5F6F8");
        assertThat(estilo(hoja, 2, 0).getFillPattern()).as("la fila 3").isEqualTo(FillPatternType.NO_FILL);
        assertThat(fondo(hoja, 1, 2)).as("solo texto: conserva la cebra").isEqualTo("F5F6F8");
        assertThat(letra(hoja, 1, 2)).isEqualTo("1B7F3B");
        assertThat(fondo(hoja, 3, 0)).as("el tono de la fila, sin cebra").isEqualTo("EEF0F3");
        assertThat(letra(hoja, 3, 0)).isEqualTo("5B6573");
        assertThat(fondo(hoja, 3, 1)).as("el de la celda gana").isEqualTo("FDE8E7");
        assertThat(estilo(hoja, 3, 1).getFont().getBold()).isTrue();
        assertThat(estilo(hoja, 2, 0).getBorderLeft()).isEqualTo(BorderStyle.THICK);
        assertThat(estilo(hoja, 2, 1).getBorderLeft()).isEqualTo(BorderStyle.NONE);

        assertThat(fondo(hoja, 4, 1)).isEqualTo("E6EEFD");
        assertThat(estilo(hoja, 4, 1).getBorderBottom()).isEqualTo(BorderStyle.DOUBLE);
        assertThat(estilo(hoja, 4, 1).getBorderTop()).isEqualTo(BorderStyle.THIN);
        assertThat(estilo(hoja, 4, 1).getFont().getBold()).isTrue();
        assertThat(hoja.getRow(4).getHeightInPoints()).isEqualTo(22);
        assertThat(estilo(hoja, 1, 0).getAlignment()).isEqualTo(HorizontalAlignment.CENTER);
        assertThat(estilo(hoja, 4, 0).getAlignment()).isNotEqualTo(HorizontalAlignment.CENTER);
    }

    @Test
    @DisplayName("AP-400 El color que la analista pidió para una columna sigue en sus filas sin cebra (AP-398)")
    void colorDeColumna() throws IOException {
        XSSFSheet hoja = releer(new Hoja(
                        "Color",
                        ENCABEZADOS,
                        FILAS,
                        TIPOS,
                        Presentacion.SIMPLE,
                        Map.of("Importe", ColorDeColumna.VERDE_CLARO))
                .con(Diseno.con(AZUL).conCebra().listo()));

        assertThat(fondo(hoja, 0, 1)).isEqualTo("05243F");
        assertThat(fondo(hoja, 1, 1)).isEqualTo("F5F6F8");
        assertThat(estilo(hoja, 2, 1).getFillForegroundColor()).isEqualTo(IndexedColors.LIGHT_GREEN.getIndex());
    }

    @Test
    @DisplayName("AP-400 Sin ancho propio, una columna usa el de su encabezado, entre 10 y 28 caracteres")
    void anchos() throws IOException {
        XSSFSheet hoja = releer(hoja(Diseno.con(AZUL).ancho("Importe", 44)));

        assertThat(hoja.getColumnWidth(0)).isEqualTo(10 * 256);
        assertThat(hoja.getColumnWidth(1)).isEqualTo(44 * 256);
        assertThat(Diseno.anchoPara(20)).isEqualTo(23);
        assertThat(Diseno.anchoPara(60)).isEqualTo(28);
    }

    @Test
    @DisplayName("AP-400 Un libro de 30.000 filas y 40 columnas lleva menos de 100 estilos, ninguna fórmula y ningún"
            + " formato condicional")
    void libroGrande(@TempDir Path carpeta) throws IOException {
        int columnas = 40;
        List<String> encabezados =
                IntStream.range(0, columnas).mapToObj(n -> "Columna " + n).toList();
        List<String> valores = IntStream.range(0, columnas)
                .mapToObj(n -> n % 2 == 0 ? "12.34" : "texto")
                .toList();
        List<TipoDeColumna> tipos = IntStream.range(0, columnas)
                .mapToObj(n -> n % 2 == 0 ? TipoDeColumna.IMPORTE : TipoDeColumna.TEXTO)
                .toList();
        Diseno.Constructor diseno = Diseno.con(AZUL).conCebra().conFiltro().columnasFijas(2);
        for (int fila = 0; fila < 30_000; fila += 3) {
            diseno.tinte(fila, 1, Tono.values()[fila % Tono.values().length].enNegrita());
        }

        Path archivo = carpeta.resolve("grande.xlsx");
        try (OutputStream salida = Files.newOutputStream(archivo)) {
            LibroDeSalida.escribir(
                    List.of(new Hoja("Grande", encabezados, Collections.nCopies(30_000, valores), tipos)
                            .con(diseno.listo())),
                    salida);
        }

        // Se mira el contenido del libro: cargar 1,2 millones de celdas para releerlas tarda casi un minuto
        Map<String, String> partes = new HashMap<>();
        try (ZipFile zip = new ZipFile(archivo.toFile())) {
            for (String nombre : List.of("xl/worksheets/sheet1.xml", "xl/styles.xml")) {
                try (InputStream parte = zip.getInputStream(zip.getEntry(nombre))) {
                    partes.put(nombre, new String(parte.readAllBytes(), StandardCharsets.UTF_8));
                }
            }
        }
        String pagina = partes.get("xl/worksheets/sheet1.xml");
        assertThat(pagina.contains("<row r=\"30001\"")).isTrue();
        assertThat(pagina.contains("<f>") || pagina.contains("<f ")).isFalse();
        assertThat(pagina.contains("conditionalFormatting")).isFalse();
        Matcher estilos = Pattern.compile("<cellXfs count=\"(\\d+)\"").matcher(partes.get("xl/styles.xml"));
        assertThat(estilos.find()).isTrue();
        assertThat(Integer.parseInt(estilos.group(1))).isBetween(5, 99);
    }

    @Test
    @DisplayName("AP-400 En un mismo libro, la hoja sin diseño sale como siempre: Calibri, encabezado solo en negrita,"
            + " 22 caracteres y nada fijo")
    void sinDisenoNoCambia() throws IOException {
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        LibroDeSalida.escribir(List.of(hoja(Diseno.con(AZUL)), new Hoja("Simple", ENCABEZADOS, FILAS, TIPOS)), salida);
        XSSFSheet hoja = new XSSFWorkbook(new ByteArrayInputStream(salida.toByteArray())).getSheet("Simple");

        assertThat(estilo(hoja, 0, 0).getFont().getFontName()).isEqualTo("Calibri");
        assertThat(estilo(hoja, 0, 0).getFont().getBold()).isTrue();
        assertThat(estilo(hoja, 0, 0).getFillPattern()).isEqualTo(FillPatternType.NO_FILL);
        assertThat(estilo(hoja, 1, 1).getDataFormatString()).isEqualTo("#,##0.00");
        assertThat(estilo(hoja, 1, 2).getDataFormatString()).isEqualTo("0");
        assertThat(hoja.getColumnWidth(0)).isEqualTo(22 * 256);
        assertThat(hoja.getPaneInformation()).isNull();
        assertThat(hoja.getTabColor()).isNull();
    }

    private static Hoja hoja(Diseno.Constructor diseno) {
        return new Hoja("Hoja", ENCABEZADOS, FILAS, TIPOS).con(diseno.listo());
    }

    private static XSSFSheet releer(Hoja hoja) throws IOException {
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        LibroDeSalida.escribir(List.of(hoja), salida);
        return new XSSFWorkbook(new ByteArrayInputStream(salida.toByteArray())).getSheetAt(0);
    }

    private static XSSFCellStyle estilo(Sheet hoja, int fila, int columna) {
        return (XSSFCellStyle) hoja.getRow(fila).getCell(columna).getCellStyle();
    }

    private static String fondo(Sheet hoja, int fila, int columna) {
        return estilo(hoja, fila, columna)
                .getFillForegroundColorColor()
                .getARGBHex()
                .substring(2);
    }

    private static String letra(Sheet hoja, int fila, int columna) {
        return estilo(hoja, fila, columna).getFont().getXSSFColor().getARGBHex().substring(2);
    }
}
