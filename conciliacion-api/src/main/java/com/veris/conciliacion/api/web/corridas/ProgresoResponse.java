package com.veris.conciliacion.api.web.corridas;

import java.time.OffsetDateTime;

/**
 * El avance de una corrida (esquema {@code Progreso}; AP-221). Si espera su turno porque ya corren todas las que se
 * permiten a la vez, {@code enCola} es verdadero y dice su posición y cuántas corren (AP-391); si no, esas dos son nulas.
 */
public record ProgresoResponse(
        long corridaId,
        String estado,
        String paso,
        String pasoEtiqueta,
        int procesados,
        int total,
        int porcentaje,
        Integer etaSegundos,
        OffsetDateTime iniciadaAt,
        OffsetDateTime actualizadoAt,
        String error,
        boolean enCola,
        Integer posicionEnCola,
        Integer corriendo) {}
