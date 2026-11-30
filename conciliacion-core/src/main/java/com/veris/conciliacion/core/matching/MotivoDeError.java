package com.veris.conciliacion.core.matching;

/**
 * Los motivos con que la corrida registra lo no cruzado, del catálogo de {@code motivos_error} (HU-036). Son los de la
 * V4 §4.6 que hoy puede decidir el cruce exacto; el catálogo ampliado sigue pendiente (G-24).
 */
public enum MotivoDeError {
    SIN_REGISTRO,
    COLISION,
    DIF_VALOR_CENTAVOS,
    RECHAZO_BANCO
}
