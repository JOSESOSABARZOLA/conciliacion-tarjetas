package com.veris.conciliacion.core.parsing;

import com.veris.conciliacion.core.pack.LayoutDelPack.ArchivoDelLayout;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import org.apache.poi.EncryptedDocumentException;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.NumberToTextConverter;

/**
 * Lee un Excel 97-2003 (HSSF) como texto, celda a celda, con las reglas de DEC-014 y SEC-052. El formato binario no
 * tiene entidades externas; aun así, una fórmula o una celda con error rechaza el archivo, y también pasar el máximo de
 * filas. Un número se toma tal como lo muestra Excel, con el convertidor de texto de POI: el importe nunca pasa por una
 * variable de coma flotante del código (AP-188; R-09).
 */
public final class LectorXls {

    private LectorXls() {}

    /**
     * @param contenido el archivo; lo cierra quien lo abrió
     * @param archivo cómo es el archivo según su layout
     * @param filasMaximas el máximo de filas de la hoja, cabecera incluida
     * @throws LecturaNoValida si no se puede leer con esas reglas
     */
    public static HojaLeida leer(InputStream contenido, ArchivoDelLayout archivo, int filasMaximas) {
        try (HSSFWorkbook libro = new HSSFWorkbook(contenido)) {
            Sheet hoja = hoja(libro, archivo);
            int filas = hoja.getLastRowNum() + 1;
            if (filas > filasMaximas) {
                throw new LecturaNoValida("La hoja tiene " + filas + " filas y el máximo es " + filasMaximas);
            }
            List<String> cabecera = archivo.tieneCabecera()
                    ? textos(hoja.getRow(archivo.filaInicioDatos() - 2), "la cabecera")
                    : List.of();
            List<HojaLeida.Fila> datos = new ArrayList<>();
            for (int indice = archivo.filaInicioDatos() - 1; indice < filas; indice++) {
                Row fila = hoja.getRow(indice);
                List<String> celdas = textos(fila, "la fila " + (indice + 1));
                if (celdas.stream().anyMatch(celda -> !celda.isEmpty())) {
                    datos.add(new HojaLeida.Fila(indice + 1, celdas));
                }
            }
            return new HojaLeida(cabecera, datos);
        } catch (EncryptedDocumentException e) {
            throw new LecturaNoValida("El Excel está cifrado");
        } catch (IOException | RuntimeException e) {
            if (e instanceof LecturaNoValida noValida) {
                throw noValida;
            }
            throw new LecturaNoValida(
                    "No es un Excel 97-2003 que se pueda leer: " + e.getClass().getSimpleName());
        }
    }

    private static Sheet hoja(HSSFWorkbook libro, ArchivoDelLayout archivo) {
        int hojas = libro.getNumberOfSheets();
        if (archivo.hojaIndice().isPresent()) {
            int indice = archivo.hojaIndice().get();
            if (indice >= hojas) {
                throw new LecturaNoValida("El layout pide la hoja " + (indice + 1) + " y el archivo tiene " + hojas);
            }
            return libro.getSheetAt(indice);
        }
        if (hojas != 1) {
            throw new LecturaNoValida("El layout no dice qué hoja leer y el archivo tiene " + hojas);
        }
        return libro.getSheetAt(0);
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
                        ? celda.getLocalDateTimeCellValue().toLocalDate().toString()
                        : NumberToTextConverter.toText(celda.getNumericCellValue());
            case BOOLEAN -> Boolean.toString(celda.getBooleanCellValue());
            case BLANK -> "";
            case FORMULA ->
                throw new LecturaNoValida(
                        "Hay una fórmula en " + donde + ", columna " + (columna + 1) + ": no se admiten (SEC-052)");
            case ERROR, _NONE ->
                throw new LecturaNoValida("Hay una celda con error en " + donde + ", columna " + (columna + 1));
        };
    }
}
