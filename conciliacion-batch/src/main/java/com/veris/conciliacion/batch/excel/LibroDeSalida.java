package com.veris.conciliacion.batch.excel;

import java.io.IOException;
import java.io.OutputStream;
import java.util.List;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;

/**
 * Un libro {@code .xlsx} de salida para descargar desde el panel (OPA-020, OPA-023): hojas de texto con una fila de
 * encabezados. Todas las celdas son texto, también los importes, que van con punto y dos decimales como en la API:
 * así nada pasa por {@code double} y nada se interpreta como fórmula. Escribe por bloques, sin guardar todo el libro en
 * memoria.
 */
public final class LibroDeSalida {

    /** Filas que se guardan en memoria mientras se escribe; las demás van al temporal de POI. */
    private static final int FILAS_EN_MEMORIA = 100;

    /** Ancho de las columnas, en caracteres. */
    private static final int ANCHO = 22;

    private static final int UNIDADES_POR_CARACTER = 256;

    /**
     * Una hoja del libro.
     *
     * @param filas cada fila con tantos valores como encabezados; un nulo es una celda vacía
     */
    public record Hoja(String nombre, List<String> encabezados, List<List<String>> filas) {}

    private LibroDeSalida() {}

    public static void escribir(List<Hoja> hojas, OutputStream salida) throws IOException {
        try (SXSSFWorkbook libro = new SXSSFWorkbook(FILAS_EN_MEMORIA)) {
            CellStyle encabezado = libro.createCellStyle();
            Font negrita = libro.createFont();
            negrita.setBold(true);
            encabezado.setFont(negrita);
            for (Hoja hoja : hojas) {
                Sheet pagina = libro.createSheet(hoja.nombre());
                for (int columna = 0; columna < hoja.encabezados().size(); columna++) {
                    pagina.setColumnWidth(columna, ANCHO * UNIDADES_POR_CARACTER);
                }
                fila(pagina, 0, hoja.encabezados(), encabezado);
                for (int n = 0; n < hoja.filas().size(); n++) {
                    fila(pagina, n + 1, hoja.filas().get(n), null);
                }
            }
            libro.write(salida);
        }
    }

    private static void fila(Sheet pagina, int numero, List<String> valores, CellStyle estilo) {
        Row fila = pagina.createRow(numero);
        for (int columna = 0; columna < valores.size(); columna++) {
            String valor = valores.get(columna);
            if (valor == null) {
                continue;
            }
            Cell celda = fila.createCell(columna);
            celda.setCellValue(valor);
            if (estilo != null) {
                celda.setCellStyle(estilo);
            }
        }
    }
}
