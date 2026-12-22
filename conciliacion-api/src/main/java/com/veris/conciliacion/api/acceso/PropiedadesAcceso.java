package com.veris.conciliacion.api.acceso;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Profile;
import org.springframework.validation.annotation.Validated;

/**
 * La política de las cuentas propias en {@code staging} y {@code prod} (DEC-075; AP-516). Sin valores por omisión: las
 * fija VERIS hasta que TI dé sus políticas (Q-82), y sin ellas la aplicación no arranca.
 *
 * @param clave lo que se exige a una contraseña nueva
 * @param intentos intentos fallidos seguidos que bloquean la cuenta
 * @param bloqueo cuánto dura el bloqueo
 */
@Profile({"staging", "prod"})
@Validated
@ConfigurationProperties(prefix = "conciliacion.acceso")
public record PropiedadesAcceso(
        @NotNull(message = "es obligatoria; se da con CONCILIACION_ACCESO_CLAVE_LONGITUD") @Valid
        Clave clave,

        @NotNull(message = "es obligatorio; se da con CONCILIACION_ACCESO_INTENTOS") @Positive
        Integer intentos,

        @NotNull(message = "es obligatorio; se da con CONCILIACION_ACCESO_BLOQUEO_MINUTOS") @Valid
        Bloqueo bloqueo) {

    /** @param longitud longitud mínima de una contraseña nueva; nunca menos de 8 (OWASP) */
    public record Clave(
            @NotNull(message = "es obligatoria; se da con CONCILIACION_ACCESO_CLAVE_LONGITUD")
            @Min(value = 8, message = "debe ser 8 o más")
            Integer longitud) {}

    /** @param minutos minutos que dura el bloqueo por intentos fallidos */
    public record Bloqueo(
            @NotNull(message = "es obligatorio; se da con CONCILIACION_ACCESO_BLOQUEO_MINUTOS") @Positive
            Integer minutos) {

        public Duration duracion() {
            return Duration.ofMinutes(minutos);
        }
    }
}
