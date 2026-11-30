package com.veris.conciliacion.core.parsing;

import java.util.List;

/**
 * La hoja de un archivo, como texto: la cabecera y las filas de datos, sin las vacías.
 *
 * @param cabecera los nombres de las columnas; vacía si el archivo no tiene cabecera
 * @param filas las filas de datos, en orden
 */
public record HojaLeida(List<String> cabecera, List<Fila> filas) {

    /**
     * Una fila de datos.
     *
     * @param linea su número en la hoja, desde 1, como lo ve quien abre el archivo
     * @param celdas el texto de cada celda, por posición
     */
    public record Fila(int linea, List<String> celdas) {

        public Fila {
            celdas = List.copyOf(celdas);
        }

        /** El texto de la celda, o vacío si la fila es más corta. */
        public String celda(int posicion) {
            return posicion < celdas.size() ? celdas.get(posicion) : "";
        }
    }

    public HojaLeida {
        cabecera = List.copyOf(cabecera);
        filas = List.copyOf(filas);
    }
}
