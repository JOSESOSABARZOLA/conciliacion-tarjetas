package com.veris.conciliacion.api.web.estadocuenta;

import jakarta.validation.constraints.Size;

/**
 * Por qué se acepta la diferencia de un cruce con el estado de cuenta: obligatoria si el monto acreditado difiere de lo
 * esperado, y queda en la auditoría (OPA-077; AP-277).
 */
public record CruceConfirmarRequest(
        @Size(max = 500, message = "admite hasta 500 caracteres")
        String justificacion) {}
