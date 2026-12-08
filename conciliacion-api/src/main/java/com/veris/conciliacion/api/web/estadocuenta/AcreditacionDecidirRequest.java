package com.veris.conciliacion.api.web.estadocuenta;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Qué decide una persona sobre una liquidación con varias acreditaciones posibles (OPA-085; AP-296).
 *
 * @param decision {@code ELEGIR} o {@code NINGUNA}
 * @param partidas con {@code ELEGIR}, el id de cada crédito elegido
 * @param justificacion con {@code ELEGIR}, por qué se acepta la diferencia; obligatoria si la hay
 * @param motivo con {@code NINGUNA}, por qué ninguno de los créditos es el pago; obligatorio
 */
public record AcreditacionDecidirRequest(
        @NotNull(message = "es obligatoria") Decision decision,

        @Size(max = 50, message = "admite hasta 50 créditos")
        List<@NotNull(message = "no admite vacíos") Long> partidas,

        @Size(max = 500, message = "admite hasta 500 caracteres")
        String justificacion,

        @Size(max = 500, message = "admite hasta 500 caracteres")
        String motivo) {

    /** Las decisiones del contrato. */
    public enum Decision {
        ELEGIR,
        NINGUNA
    }
}
