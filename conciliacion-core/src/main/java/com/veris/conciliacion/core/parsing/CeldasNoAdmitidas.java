package com.veris.conciliacion.core.parsing;

import com.veris.conciliacion.core.parsing.ResultadoNormalizacion.Anotacion;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Las celdas de datos que rechazan un Excel, una fórmula o una celda con error (DEC-014, SEC-052), reunidas para decirlas
 * todas y no solo la primera (AP-541). Ninguna fórmula se calcula. Se cuentan todas y se guardan las primeras
 * {@value #MAXIMO}, para que un archivo hecho a propósito no llene la memoria.
 */
final class CeldasNoAdmitidas {

    private static final int MAXIMO = 500;

    private final Map<Integer, List<String>> porFila = new TreeMap<>();
    private LecturaNoValida primera;
    private int total;

    /** @param fila desde 1, como la ve quien abre el archivo; @param columna desde 0 */
    void formula(int fila, int columna) {
        anotar(fila, "Fórmula en la columna " + (columna + 1), LibroExcel.formula("la fila " + fila, columna));
    }

    /** @param fila desde 1, como la ve quien abre el archivo; @param columna desde 0 */
    void conError(int fila, int columna) {
        anotar(
                fila,
                "Celda con error en la columna " + (columna + 1),
                LibroExcel.celdaConError("la fila " + fila, columna));
    }

    private void anotar(int fila, String motivo, LecturaNoValida sola) {
        if (primera == null) {
            primera = sola;
        }
        if (total < MAXIMO) {
            porFila.computeIfAbsent(fila, sinCeldas -> new ArrayList<>()).add(motivo);
        }
        total++;
    }

    /** @throws LecturaNoValida si se anotó alguna: con una, su motivo; con varias, cuántas son y sus filas */
    void comprobar() {
        if (total == 0) {
            return;
        }
        List<Anotacion> filas = porFila.entrySet().stream()
                .map(fila -> new Anotacion(fila.getKey(), String.join("; ", fila.getValue())))
                .toList();
        String motivo = total == 1
                ? primera.getMessage()
                : "Hay " + total + " celdas con una fórmula o con un error, y no se admiten (SEC-052). La primera: "
                        + primera.getMessage();
        throw new LecturaNoValida(motivo, filas);
    }
}
