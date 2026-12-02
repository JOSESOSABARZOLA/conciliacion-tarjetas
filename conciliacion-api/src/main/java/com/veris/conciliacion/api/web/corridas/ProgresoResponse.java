package com.veris.conciliacion.api.web.corridas;

import java.time.OffsetDateTime;

/** El avance de una corrida (esquema {@code Progreso}; AP-221). */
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
        String error) {}
