package com.veris.conciliacion.api.web.sesion;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * El cuerpo de {@code postAuthLogin} (OPA-001): el correo y, fuera del perfil local, la contraseña (DEC-075). El acceso
 * de prueba del perfil local la ignora.
 */
public record SesionIniciarRequest(
        @NotBlank @Email String email, @Size(max = 256) String password) {}
