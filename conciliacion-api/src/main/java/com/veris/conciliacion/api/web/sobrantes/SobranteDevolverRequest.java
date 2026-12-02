package com.veris.conciliacion.api.web.sobrantes;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Por qué se devuelve un sobrante a errores: queda en la auditoría y en el error nuevo (OPA-037). */
public record SobranteDevolverRequest(
        @NotBlank(message = "es obligatorio") @Size(max = 500, message = "admite hasta 500 caracteres")
        String motivo) {}
