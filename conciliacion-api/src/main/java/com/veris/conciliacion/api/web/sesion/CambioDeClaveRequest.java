package com.veris.conciliacion.api.web.sesion;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Esquema {@code CambioDeClave} (OPA-094). */
public record CambioDeClaveRequest(
        @NotNull @Size(max = 256) String claveActual,
        @NotNull @Size(max = 256) String claveNueva) {

    /** Sin las contraseñas, para que nunca lleguen a un registro. */
    @Override
    public String toString() {
        return "CambioDeClaveRequest[...]";
    }
}
