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
    SOBRANTES,
    /**
     * Los vales de liquidaciones que el banco todavía no pagó: no se cruzan con las cuentas por cobrar hasta que se
     * confirme su pago (AP-293, D-P3). En la preparación son todos los vales válidos.
     */
    ESPERANDO_BANCO;

    /** La clave del término en {@code corridas.resultados}. */
    public String clave() {
        return name().toLowerCase(Locale.ROOT);
    }
}
