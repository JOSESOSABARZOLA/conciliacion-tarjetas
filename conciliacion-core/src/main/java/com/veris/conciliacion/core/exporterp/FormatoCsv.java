package com.veris.conciliacion.core.exporterp;

/**
 * Cómo se escribe el archivo al ERP ({@code contabilizacion.formato_csv}): sin campos vacíos, salvo las columnas que la
 * plantilla declara vacías, con números sin separadores de miles y en el orden fijo de la plantilla (DIN-21).
 *
 * @param delimitador el separador de columnas
 * @param decimal el separador decimal
 * @param cabecera si la primera línea lleva los nombres de las columnas de la plantilla, tal cual (AP-260, B-04)
 */
public record FormatoCsv(String delimitador, String decimal, boolean cabecera) {

    /** Sin cabecera. */
    public FormatoCsv(String delimitador, String decimal) {
        this(delimitador, decimal, false);
    }
}
