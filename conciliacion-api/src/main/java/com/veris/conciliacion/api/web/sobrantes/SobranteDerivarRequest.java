package com.veris.conciliacion.api.web.sobrantes;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

/** Los sobrantes que se derivan (OPA-036). */
public record SobranteDerivarRequest(
        @NotEmpty(message = "es obligatorio") @Size(max = 500, message = "admite hasta 500 sobrantes")
        List<Long> sobranteIds) {}
