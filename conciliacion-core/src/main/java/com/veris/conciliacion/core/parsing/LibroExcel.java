package com.veris.conciliacion.core.parsing;

import com.veris.conciliacion.core.pack.LayoutDelPack.ArchivoDelLayout;
import java.time.LocalDateTime;

/**
 * Las reglas de lectura de un Excel que no dependen de su formato (DEC-014, SEC-052): qué hoja se lee, cómo se escribe
 * una fecha y los mensajes de rechazo. Las comparten {@link HojaXlsEnFlujo} (Excel 97-2003) y {@link HojaEnFlujo}
 * (Excel 2007+), que leen la hoja en flujo, sin cargar el libro entero (AP-261, AP-389). Una fórmula o una celda con
 * error rechaza el archivo ({@link CeldasNoAdmitidas}), y también pasar el máximo de filas. Un número se toma tal como lo muestra Excel: nunca pasa
 * por una variable de coma flotante del código (AP-188; R-09).
 */
final class LibroExcel {

    /** Dónde está una celda de la cabecera, en un motivo. */
    static final String CABECERA = "la cabecera";

    private LibroExcel() {}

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

    static LecturaNoValida demasiadasFilas(int filasMaximas) {
        return new LecturaNoValida("La hoja tiene más de " + filasMaximas + " filas y el máximo es " + filasMaximas);
    }

    static LecturaNoValida formula(String donde, int columna) {
        return new LecturaNoValida(
                "Hay una fórmula en " + donde + ", columna " + (columna + 1) + ": no se admiten (SEC-052)");
    }

    static LecturaNoValida celdaConError(String donde, int columna) {
        return new LecturaNoValida("Hay una celda con error en " + donde + ", columna " + (columna + 1));
    }
}
