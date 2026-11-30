package com.veris.conciliacion.api.sinteticos;

/**
 * Los tres Excel de la entrega de Diners por el SFTP (AP-009 §3.2; AP-187): Diners y Discover, Visa y Mastercard. La
 * hoja empieza por el prefijo de cada archivo, como en los reales, seguido de una marca de sintético.
 */
enum GrupoDiners {
    DI("LIQUIDADOS_DI.XLS", "DCDISINTETICO"),
    ID("LIQUIDADOS_ID.XLS", "IDVISINTETICO"),
    IDMC("LIQUIDADOS_IDMC.XLS", "IDMCSINTETICO");

    private final String archivo;
    private final String hoja;

    GrupoDiners(String archivo, String hoja) {
        this.archivo = archivo;
        this.hoja = hoja;
    }

    String archivo() {
        return archivo;
    }

    String hoja() {
        return hoja;
    }
}
