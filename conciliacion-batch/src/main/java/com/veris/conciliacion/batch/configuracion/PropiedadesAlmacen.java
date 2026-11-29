package com.veris.conciliacion.batch.configuracion;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Almacén de archivos: el volumen del servidor detrás del puerto de almacén (DEC-023).
 *
 * <p>Obligatoria en todos los perfiles y sin valor por omisión: si falta, la aplicación no arranca
 * (SEC-072). Se da con la variable {@code CONCILIACION_ALMACEN_RUTA}.
 *
 * @param ruta ruta del volumen del almacén
 */
@Validated
@ConfigurationProperties(prefix = "conciliacion.almacen")
public record PropiedadesAlmacen(
        @NotBlank(message = "es obligatoria; se da con CONCILIACION_ALMACEN_RUTA")
        String ruta) {}
