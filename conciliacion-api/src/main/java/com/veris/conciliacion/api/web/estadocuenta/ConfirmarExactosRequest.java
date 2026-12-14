package com.veris.conciliacion.api.web.estadocuenta;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Confirmar en bloque las liquidaciones que cuadran al centavo (OPA-087; AP-372): la declaración de quien confirma y,
 * si eligió, los cruces elegidos. Sin ellos, todos los del corte que cuadran.
 */
public record ConfirmarExactosRequest(
        @NotNull(message = "es obligatoria") Boolean revisado,

        @Size(min = 1, max = 2000, message = "admite de 1 a 2000 cruces")
        List<@NotNull(message = "no admite vacíos") Long> cruceIds) {}
