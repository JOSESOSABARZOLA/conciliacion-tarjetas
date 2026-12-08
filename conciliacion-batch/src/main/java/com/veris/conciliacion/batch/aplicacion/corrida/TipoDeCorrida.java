package com.veris.conciliacion.batch.aplicacion.corrida;

/**
 * El tipo de una corrida ({@code corridas.tipo}), que decide su job. El proceso va en tres etapas (AP-293): la
 * preparación (etapa 1), el cruce con el estado de cuenta, que decide una persona (etapa 2), y la conciliación con las
 * cuentas por cobrar (etapa 3). El reproceso vuelve a cruzar los errores abiertos (FLN-07).
 */
public enum TipoDeCorrida {
    /** Etapa 1: normaliza, separa los rechazados y calcula, sin el reporte del ERP (V007). */
    PREPARACION,
    /** Etapa 3: cruza con el reporte del ERP los vales de las liquidaciones que el banco pagó. */
    CONCILIACION,
    REPROCESO_ERRORES
}
