package com.veris.conciliacion.api.web.corridas;

import java.time.OffsetDateTime;

/** Una corrida en una lista ({@code CorridaResumen} del contrato 0.7.0-borrador, AP-220). */
public record CorridaResumenResponse(
        long id,
        long bancoId,
        long corteId,
        String tipo,
        String estado,
        OffsetDateTime iniciadaAt,
        OffsetDateTime finalizadaAt,
        Boolean cuadra,
        String pctCruce) {}
