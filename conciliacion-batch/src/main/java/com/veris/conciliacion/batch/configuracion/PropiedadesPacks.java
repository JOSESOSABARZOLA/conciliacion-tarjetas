package com.veris.conciliacion.batch.configuracion;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Dónde están los packs y de qué commit vienen (AP-186). Las dos son obligatorias: sin ellas la aplicación no
 * arranca (SEC-072). El commit se sella en cada pack desplegado ({@code bank_packs.git_commit}).
 *
 * @param ruta carpeta {@code config/} con {@code schema/}, {@code common/} y {@code banks/}
 * @param commit commit de Git del que viene esa carpeta
 */
@Validated
@ConfigurationProperties(prefix = "conciliacion.packs")
public record PropiedadesPacks(
        @NotBlank(message = "es obligatoria; se da con CONCILIACION_PACKS_RUTA")
        String ruta,

        @NotBlank(message = "es obligatorio; se da con CONCILIACION_PACKS_COMMIT")
        String commit) {}
