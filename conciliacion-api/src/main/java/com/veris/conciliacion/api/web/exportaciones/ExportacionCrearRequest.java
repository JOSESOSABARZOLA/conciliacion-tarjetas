package com.veris.conciliacion.api.web.exportaciones;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.LocalDate;
import java.util.List;

/**
 * Generar los archivos al ERP de un corte (OPA-040). {@code modo} se admite porque está en el contrato, pero todavía no
 * cambia nada: el modo piloto no está diseñado.
 */
public record ExportacionCrearRequest(
        @NotNull Long corteId,
        @NotNull LocalDate fechaContable,
        @NotEmpty List<String> plantillas,
        @NotNull Boolean confirmarParcial,
        @Pattern(regexp = "PRODUCCION|PILOTO") String modo) {}
