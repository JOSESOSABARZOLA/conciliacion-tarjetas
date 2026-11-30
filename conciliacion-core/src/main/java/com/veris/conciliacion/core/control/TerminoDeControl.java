package com.veris.conciliacion.core.control;

import java.util.Locale;

/**
 * Los términos que suman en la ecuación de control (RB-29). La forma ampliada es provisional (D-6): por eso cada
 * término se guarda por separado en el resultado de la corrida, con la clave de {@code corridas.resultados}.
 */
public enum TerminoDeControl {
    CONCILIADAS,
    PENDIENTES_LEGITIMAS,
    PROPUESTAS_DEBILES,
    ERRORES_ABIERTOS,
    RECHAZADAS,
    SOBRANTES;

    /** La clave del término en {@code corridas.resultados}. */
    public String clave() {
        return name().toLowerCase(Locale.ROOT);
    }
}
