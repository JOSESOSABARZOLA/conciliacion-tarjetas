package com.veris.conciliacion.api.web.cruces;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** Los cruces propuestos que se confirman de una vez (OPA-034). */
public record MatchConfirmarLoteRequest(
        @NotEmpty(message = "es obligatorio") @Size(max = 500, message = "admite hasta 500 cruces")
        List<@NotNull(message = "no admite vacíos") Long> matchIds) {}
