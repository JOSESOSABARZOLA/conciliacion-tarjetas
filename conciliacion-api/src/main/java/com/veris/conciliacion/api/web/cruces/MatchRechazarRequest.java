package com.veris.conciliacion.api.web.cruces;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Por qué se rechaza un cruce propuesto: queda en la auditoría y en la bandeja de errores (OPA-033). */
public record MatchRechazarRequest(
        @NotBlank(message = "es obligatorio") @Size(max = 500, message = "admite hasta 500 caracteres")
        String motivo) {}
