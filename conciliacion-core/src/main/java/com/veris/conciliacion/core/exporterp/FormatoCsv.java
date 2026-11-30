package com.veris.conciliacion.core.exporterp;

/**
 * Cómo se escribe el archivo al ERP ({@code contabilizacion.formato_csv}): sin campos vacíos, con números sin
 * separadores de miles y en el orden fijo de la plantilla (DIN-21).
 *
 * @param delimitador el separador de columnas
 * @param decimal el separador decimal
 */
public record FormatoCsv(String delimitador, String decimal) {}
