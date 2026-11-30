package com.veris.conciliacion.api.web.sesion;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

/** El cuerpo del acceso de prueba (AP-192, cambio 1 del contrato). */
public record SesionIniciarRequest(@NotBlank @Email String email) {}
