package com.veris.conciliacion.api.web.errores;

import jakarta.validation.constraints.NotNull;

/** A quién se asigna la investigación de un error (OPA-028; AP-223). */
public record ErrorAsignarRequest(
        @NotNull(message = "es obligatorio") Long asignadoA) {}
