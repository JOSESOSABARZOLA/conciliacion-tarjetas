package com.veris.conciliacion.batch.excel;

import static com.veris.conciliacion.batch.excel.LibroDeSalida.TipoDeColumna.ENTERO;
import static com.veris.conciliacion.batch.excel.LibroDeSalida.TipoDeColumna.IMPORTE;
import static com.veris.conciliacion.batch.excel.LibroDeSalida.TipoDeColumna.TEXTO;

import com.veris.conciliacion.batch.excel.LibroDeSalida.TipoDeColumna;
import java.io.IOException;
import java.io.OutputStream;
import java.util.List;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;

/**
 * La hoja «Plantilla» con la forma exacta de la que la analista prepara a mano (AP-403): dos filas de títulos, la primera
 * con la fuente de cada dato y la segunda con su nombre, y el filtro en la segunda. Los títulos van tal como están en su
 * archivo, con sus espacios al final y con la autorización bajo el título «COMISION»: no se corrigen, porque son el
 * formato. Los números van sin separador de miles ni fórmulas.
 */
public final class HojaDePlantilla {

    public static final String NOMBRE = "Plantilla";

    /** Una columna de la plantilla: de dónde sale su dato, cómo se llama y cómo se escribe. */
    private record Columna(String fuente, String titulo, TipoDeColumna tipo) {}

    private static final List<Columna> COLUMNAS = List.of(
            new Columna("EUNREC", "RECAP", ENTERO),
            new Columna("EUNUVA", "VALE", ENTERO),
            new Columna("Marca", "TARJETA", TEXTO),
            new Columna("total vale", "CONSUMO ", IMPORTE),
            new Columna("EUEJNR", "LIQUIDACION", TEXTO),
            new Columna("EUOENU", "FECHA DE VALE", ENTERO),
            new Columna("", "FECHA DE PAGO", ENTERO),
            new Columna("EUJ6NB", "COMISION", ENTERO),
            new Columna("banco", "NETO A PAGAR ", IMPORTE),
            new Columna("EUT8VL", "COMISION ", IMPORTE),
            new Columna("EUUAVL", "RTE IVA", IMPORTE),
            new Columna("EURETE", "RTE FTE ", IMPORTE),
            new Columna("", "VALOR TOTAL", IMPORTE));

    /** El total del vale: sus dos títulos van en amarillo. */
    private static final int COLUMNA_CONSUMO = 3;

    /** La marca y el total del vale no llevan la negrita de los códigos del archivo. */
    private static final List<Integer> FUENTES_SIN_NEGRITA = List.of(2, COLUMNA_CONSUMO);

    private static final int FILAS_DE_TITULOS = 2;
    private static final int FILAS_EN_MEMORIA = 100;
    private static final int UNIDADES_POR_CARACTER = 256;
    private static final int ANCHO = 14;
    private static final short TAMANO_DE_LA_FUENTE = 10;

    private HojaDePlantilla() {}

    /** @param filas cada una con un valor por columna, en su orden; un nulo es una celda vacía */
    public static void escribir(List<List<String>> filas, OutputStream salida) throws IOException {
        try (SXSSFWorkbook libro = new SXSSFWorkbook(FILAS_EN_MEMORIA)) {
            Sheet hoja = libro.createSheet(NOMBRE);
            titulos(libro, hoja);
            CellStyle general = libro.getCellStyleAt(0);
            for (int n = 0; n < filas.size(); n++) {
                Row fila = hoja.createRow(FILAS_DE_TITULOS + n);
                List<String> valores = filas.get(n);
                for (int columna = 0; columna < COLUMNAS.size(); columna++) {
                    String valor = valores.get(columna);
                    if (valor != null) {
                        LibroDeSalida.valor(
                                fila.createCell(columna),
                                valor,
                                COLUMNAS.get(columna).tipo(),
                                general);
                    }
                }
            }
            hoja.setAutoFilter(new CellRangeAddress(
                    FILAS_DE_TITULOS - 1, FILAS_DE_TITULOS - 1 + filas.size(), 0, COLUMNAS.size() - 1));
            libro.write(salida);
        }
    }

    private static void titulos(SXSSFWorkbook libro, Sheet hoja) {
        Font negrita = libro.createFont();
        negrita.setFontName("Arial");
        negrita.setFontHeightInPoints(TAMANO_DE_LA_FUENTE);
        negrita.setBold(true);
        CellStyle fuente = libro.createCellStyle();
        fuente.setFont(negrita);
        CellStyle amarillo = libro.createCellStyle();
        amarillo.setFillForegroundColor(IndexedColors.YELLOW.getIndex());
        amarillo.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        Row fuentes = hoja.createRow(0);
        Row titulos = hoja.createRow(1);
        for (int n = 0; n < COLUMNAS.size(); n++) {
            Columna columna = COLUMNAS.get(n);
            hoja.setColumnWidth(n, ANCHO * UNIDADES_POR_CARACTER);
            Cell titulo = titulos.createCell(n);
            titulo.setCellValue(columna.titulo());
            if (n == COLUMNA_CONSUMO) {
                titulo.setCellStyle(amarillo);
            }
            if (columna.fuente().isEmpty()) {
                continue;
            }
            Cell celda = fuentes.createCell(n);
            celda.setCellValue(columna.fuente());
            if (n == COLUMNA_CONSUMO) {
                celda.setCellStyle(amarillo);
            } else if (!FUENTES_SIN_NEGRITA.contains(n)) {
                celda.setCellStyle(fuente);
            }
        }
    }
}
