package com.veris.conciliacion.batch.aplicacion.ingesta;

import java.time.OffsetDateTime;

/** Qué pasó con un archivo al recibirlo. */
public sealed interface ResultadoRecepcion {

    /** Guardado y registrado como {@code RECIBIDO}; falta validarlo. */
    record Recibido(long archivoId) implements ResultadoRecepcion {}

    /** Idéntico a uno ya recibido: no se procesa (CA-002-03). Dice cuál es el original y cuándo llegó. */
    record Duplicado(long originalId, OffsetDateTime recibidoAt) implements ResultadoRecepcion {}

    /** Supera el tamaño máximo: no se guarda ni se registra, y queda auditado (SEC-050). */
    record DemasiadoGrande(long limiteBytes) implements ResultadoRecepcion {}

    /** No se pudo guardar la copia: no se procesa y es una alerta (CA-002-04). */
    record NoGuardado(String motivo) implements ResultadoRecepcion {}

    /** No se puede recibir, por ejemplo porque el banco no existe. */
    record NoRecibido(String motivo) implements ResultadoRecepcion {}
}
