package com.veris.conciliacion.core.exporterp;

import com.veris.conciliacion.core.canonical.Money;

/**
 * Cómo se escribe el archivo al ERP ({@code contabilizacion.formato_csv}): sin campos vacíos, salvo las columnas que la
 * plantilla declara vacías, con números sin separadores de miles y en el orden fijo de la plantilla (DIN-21).
 *
 * @param delimitador el separador de columnas
 * @param decimal el separador decimal
 * @param cabecera si la primera línea lleva los nombres de las columnas de la plantilla, tal cual (AP-260, B-04)
 * @param decimalesMinimos cuántos decimales se escriben como mínimo, 1 o 2: con 1, un cero en el segundo decimal no se
 *     escribe ({@code 100.0}, {@code 25.5}, {@code 25.04}), como en el archivo de VERIS (AP-491). Solo cambia la forma
 */
public record FormatoCsv(String delimitador, String decimal, boolean cabecera, int decimalesMinimos) {

    public FormatoCsv {
        if (decimalesMinimos < 1 || decimalesMinimos > Money.ESCALA) {
            throw new IllegalArgumentException("Los decimales mínimos de un importe son 1 o " + Money.ESCALA);
        }
    }

    /** Con todos los decimales. */
    public FormatoCsv(String delimitador, String decimal, boolean cabecera) {
        this(delimitador, decimal, cabecera, Money.ESCALA);
    }

    /** Sin cabecera y con todos los decimales. */
    public FormatoCsv(String delimitador, String decimal) {
        this(delimitador, decimal, false);
    }
}
