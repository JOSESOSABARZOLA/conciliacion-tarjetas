package com.veris.conciliacion.api.web.exportaciones;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.List;

/** Lo que se quiere generar, para validarlo y verlo antes (OPA-039). */
public record ExportacionPrevisualizarRequest(
        @NotNull Long corteId,
        @NotNull LocalDate fechaContable,
        @NotEmpty List<String> plantillas,
        @NotNull Boolean confirmarParcial) {}
