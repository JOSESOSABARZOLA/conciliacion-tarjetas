package com.veris.conciliacion.api.web.errores;

import com.veris.conciliacion.batch.aplicacion.errores.ErrorConciliacionService.Accion;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** Una acción sobre uno o varios errores (OPA-027). */
public record ErrorAccionesRequest(
        @NotEmpty(message = "es obligatorio") @Size(max = 500, message = "admite hasta 500 errores")
        List<Long> errorIds,

        @NotNull(message = "es obligatoria") Accion accion,
        @NotNull(message = "es obligatorio") @Valid Parametros parametros) {

    /** Según la acción: la justificación al descartar; los demás, de acciones aún no disponibles (AP-223). */
    public record Parametros(
            Long bancoDestinoId,
            String valorCorregido,

            @Size(max = 500, message = "admite hasta 500 caracteres")
            String justificacion) {}
}
