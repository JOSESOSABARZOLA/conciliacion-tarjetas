package com.veris.conciliacion.batch.aplicacion.corrida;

/**
 * Una corrida creada y confirmada en la base: el job se lanza después de la transacción, de forma asíncrona
 * (BACKEND_COMPONENT_DESIGN §7.2).
 *
 * @param tipo cada tipo tiene su job: la preparación, la conciliación y el reproceso de errores (AP-293; FLN-07)
 */
public record CorridaLanzada(long corridaId, TipoDeCorrida tipo) {}
