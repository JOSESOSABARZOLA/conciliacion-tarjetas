package com.veris.conciliacion.batch.aplicacion.corrida;

/**
 * Las claves de una corrida en el contexto de diagnóstico (MDC) de los registros técnicos ({@code
 * LOGGING_AND_OBSERVABILITY.md §3.2}; RNF-060). Las coloca el hilo de la corrida al empezar y cada paso de su job, y
 * se retiran al terminar.
 */
public final class ClavesDelRegistro {

    /** El identificador de la corrida, en toda línea de una corrida. */
    public static final String CORRIDA = "corridaId";

    /** El código del paso en curso ({@code PREPARAR}, {@code NORMALIZAR}, {@code CRUZAR}…). */
    public static final String PASO = "paso";

    private ClavesDelRegistro() {}
}
