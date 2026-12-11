package com.veris.conciliacion.core.parsing;

import com.veris.conciliacion.core.pack.LayoutDelPack.ArchivoDelLayout;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.NumberToTextConverter;

/**
 * La lectura de un libro de Excel 97-2003 ya abierto: la hoja del layout, la cabecera y las filas, celda a celda y como
 * texto (DEC-014, SEC-052). Una fórmula o una celda con error rechaza el archivo, y también pasar el máximo de filas.
 * Un número se toma tal como lo muestra Excel: nunca pasa por una variable de coma flotante del código (AP-188; R-09).
 *
 * <p>Las reglas que no dependen de cómo se abre el libro (qué hoja se lee, cómo se escribe un número o una fecha y los
 * mensajes de rechazo) las comparte con {@link HojaEnFlujo}, que lee los Excel 2007+ sin cargarlos enteros.
 */
final class LibroExcel {

    private LibroExcel() {}

    /** @param alLeerLaCabecera recibe la cabecera antes de leer las filas, como en {@link HojaEnFlujo} (AP-341) */
    static HojaLeida leer(
            Workbook libro, ArchivoDelLayout archivo, int filasMaximas, Consumer<List<String>> alLeerLaCabecera) {
        Sheet hoja = hoja(libro, archivo);
        int filas = hoja.getLastRowNum() + 1;
        if (filas > filasMaximas) {
            throw new LecturaNoValida("La hoja tiene " + filas + " filas y el máximo es " + filasMaximas);
        }
        List<String> cabecera =
                archivo.tieneCabecera() ? textos(hoja.getRow(archivo.filaInicioDatos() - 2), "la cabecera") : List.of();
        if (archivo.tieneCabecera()) {
            alLeerLaCabecera.accept(cabecera);
        }
        List<HojaLeida.Fila> datos = new ArrayList<>();
        for (int indice = archivo.filaInicioDatos() - 1; indice < filas; indice++) {
            Row fila = hoja.getRow(indice);
            List<String> celdas = textos(fila, "la fila " + (indice + 1));
            if (celdas.stream().anyMatch(celda -> !celda.isEmpty())) {
                datos.add(new HojaLeida.Fila(indice + 1, celdas));
            }
        }
        return new HojaLeida(cabecera, datos);
    }

    private static Sheet hoja(Workbook libro, ArchivoDelLayout archivo) {
        return libro.getSheetAt(indiceDeLaHoja(archivo, libro.getNumberOfSheets()));
    }

    /**
     * Qué hoja se lee, desde 0: la que da el layout o, si no la da, la única del libro.
     *
     * @throws LecturaNoValida si el layout pide una hoja que no existe, o no la da y el libro tiene varias
     */
    static int indiceDeLaHoja(ArchivoDelLayout archivo, int hojas) {
        if (archivo.hojaIndice().isPresent()) {
            int indice = archivo.hojaIndice().get();
            if (indice >= hojas) {
                throw new LecturaNoValida("El layout pide la hoja " + (indice + 1) + " y el archivo tiene " + hojas);
            }
            return indice;
        }
        if (hojas != 1) {
            throw new LecturaNoValida("El layout no dice qué hoja leer y el archivo tiene " + hojas);
        }
        return 0;
    }

    /** Una fecha, en el formato canónico AAAA-MM-DD. */
    static String fecha(LocalDateTime valor) {
        return valor.toLocalDate().toString();
    }

    static LecturaNoValida formula(String donde, int columna) {
        return new LecturaNoValida(
                "Hay una fórmula en " + donde + ", columna " + (columna + 1) + ": no se admiten (SEC-052)");
    }

    static LecturaNoValida celdaConError(String donde, int columna) {
        return new LecturaNoValida("Hay una celda con error en " + donde + ", columna " + (columna + 1));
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
                        ? fecha(celda.getLocalDateTimeCellValue())
                        : NumberToTextConverter.toText(celda.getNumericCellValue());
            case BOOLEAN -> Boolean.toString(celda.getBooleanCellValue());
            case BLANK -> "";
            case FORMULA -> throw formula(donde, columna);
            case ERROR, _NONE -> throw celdaConError(donde, columna);
        };
    }
}
