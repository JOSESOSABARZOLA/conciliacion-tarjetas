package com.veris.conciliacion.core.parsing;

import com.veris.conciliacion.core.pack.LayoutDelPack.ArchivoDelLayout;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.NumberToTextConverter;

/**
 * La lectura de un Excel 97-2003 cargándolo entero, como se hacía antes de leerlo en flujo (AP-389). Solo sirve de
 * referencia: {@link HojaXlsEnFlujoTest} comprueba que el lector en flujo da lo mismo.
 */
final class LibroXlsEnMemoria {

    private LibroXlsEnMemoria() {}

    static HojaLeida leer(byte[] contenido, ArchivoDelLayout archivo) {
        try (HSSFWorkbook libro = new HSSFWorkbook(new ByteArrayInputStream(contenido))) {
            Sheet hoja = libro.getSheetAt(LibroExcel.indiceDeLaHoja(archivo, libro.getNumberOfSheets()));
            int filas = hoja.getLastRowNum() + 1;
            List<String> cabecera = archivo.tieneCabecera()
                    ? textos(hoja.getRow(archivo.filaInicioDatos() - 2), "la cabecera")
                    : List.of();
            List<HojaLeida.Fila> datos = new ArrayList<>();
            for (int indice = archivo.filaInicioDatos() - 1; indice < filas; indice++) {
                List<String> celdas = textos(hoja.getRow(indice), "la fila " + (indice + 1));
                if (celdas.stream().anyMatch(celda -> !celda.isEmpty())) {
                    datos.add(new HojaLeida.Fila(indice + 1, celdas));
                }
            }
            return new HojaLeida(cabecera, datos);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<String> textos(Row fila, String donde) {
        List<String> textos = new ArrayList<>();
        if (fila == null) {
            return textos;
        }
        for (int columna = 0; columna < fila.getLastCellNum(); columna++) {
            textos.add(texto(fila.getCell(columna), donde, columna));
        }
        return textos;
    }

    private static String texto(Cell celda, String donde, int columna) {
        if (celda == null) {
            return "";
        }
        return switch (celda.getCellType()) {
            case STRING -> celda.getStringCellValue();
            case NUMERIC ->
                DateUtil.isCellDateFormatted(celda)
                        ? LibroExcel.fecha(celda.getLocalDateTimeCellValue())
                        : NumberToTextConverter.toText(celda.getNumericCellValue());
            case BOOLEAN -> Boolean.toString(celda.getBooleanCellValue());
            case BLANK -> "";
            case FORMULA -> throw LibroExcel.formula(donde, columna);
            case ERROR, _NONE -> throw LibroExcel.celdaConError(donde, columna);
        };
    }
}
