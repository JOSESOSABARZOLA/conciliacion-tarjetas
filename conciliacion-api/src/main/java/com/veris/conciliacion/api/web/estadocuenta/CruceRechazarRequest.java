package com.veris.conciliacion.api.web.estadocuenta;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Por qué se rechaza un cruce con el estado de cuenta: queda en la auditoría (OPA-078). */
public record CruceRechazarRequest(
        @NotBlank(message = "es obligatorio") @Size(max = 500, message = "admite hasta 500 caracteres")
        String motivo) {}
