package com.veris.conciliacion.batch.configuracion;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * La carpeta local que hace de SFTP mientras no haya acceso al real (DEC-059). Dentro, una subcarpeta por banco con su
 * código, por ejemplo {@code diners/}. Sin carpeta no hay recepción automática; la carga manual sigue funcionando.
 *
 * @param carpeta carpeta que se revisa; vacía si no hay recepción automática
 * @param intervalo cada cuánto se revisa; obligatorio si hay carpeta
 */
@ConfigurationProperties(prefix = "conciliacion.recepcion")
public record PropiedadesRecepcion(String carpeta, Duration intervalo) {

    public PropiedadesRecepcion {
        if (carpeta != null
                && !carpeta.isBlank()
                && (intervalo == null || intervalo.isNegative() || intervalo.isZero())) {
            throw new IllegalArgumentException(
                    "Con CONCILIACION_RECEPCION_CARPETA hace falta CONCILIACION_RECEPCION_INTERVALO, positivo (por"
                            + " ejemplo PT1M)");
        }
    }

    public boolean activa() {
        return carpeta != null && !carpeta.isBlank();
    }
}
