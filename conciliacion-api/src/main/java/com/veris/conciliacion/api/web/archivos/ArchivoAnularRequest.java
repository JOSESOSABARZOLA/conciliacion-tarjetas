package com.veris.conciliacion.api.web.archivos;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Por qué se anula un archivo: queda en la auditoría (AP-219). */
public record ArchivoAnularRequest(
        @NotBlank(message = "es obligatorio") @Size(max = 500, message = "admite hasta 500 caracteres")
        String motivo) {}
