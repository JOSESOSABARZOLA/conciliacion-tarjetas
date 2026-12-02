package com.veris.conciliacion.batch.aplicacion.corrida;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;

/** El porcentaje de vales conciliados de una corrida, como lo muestran el tablero y el corte (SCR-002, SCR-006). */
public final class PorcentajeDeCruce {

    private static final int ESCALA = 2;
    private static final BigDecimal CIEN = new BigDecimal("100");

    private PorcentajeDeCruce() {}

    /**
     * @param conciliadas los vales conciliados de la corrida
     * @param total todos los vales de la corrida
     * @return el porcentaje con dos decimales, redondeado a la mitad; vacío si la corrida no tiene vales
     */
    public static Optional<BigDecimal> de(long conciliadas, long total) {
        if (total == 0) {
            return Optional.empty();
        }
        return Optional.of(BigDecimal.valueOf(conciliadas)
                .multiply(CIEN)
                .divide(BigDecimal.valueOf(total), ESCALA, RoundingMode.HALF_UP));
    }
}
