package com.veris.conciliacion.batch.aplicacion.corrida;

/** Lo que pide quien lanza una corrida (OPA-013, contrato 0.20.0-borrador; AP-293). */
public enum Etapa {
    /** Etapa 1: una corrida {@link TipoDeCorrida#PREPARACION}. */
    PREPARAR,
    /** Etapa 3: una corrida {@link TipoDeCorrida#CONCILIACION}. */
    CONCILIAR
}
