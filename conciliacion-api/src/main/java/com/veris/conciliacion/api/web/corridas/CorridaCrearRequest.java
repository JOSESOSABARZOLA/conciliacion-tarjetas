package com.veris.conciliacion.api.web.corridas;

import jakarta.validation.constraints.NotNull;

/** Lanzar la corrida de un banco y un corte (OPA-013). */
public record CorridaCrearRequest(
        @NotNull Long bancoId, @NotNull Long corteId) {}
