package com.veris.conciliacion.batch.aplicacion.corrida;

/**
 * Una corrida creada y confirmada en la base: el job se lanza después de la transacción, de forma asíncrona
 * (BACKEND_COMPONENT_DESIGN §7.2).
 *
 * @param reproceso si es un reproceso de los errores abiertos, que tiene su propio job (FLN-07)
 */
public record CorridaLanzada(long corridaId, boolean reproceso) {}
