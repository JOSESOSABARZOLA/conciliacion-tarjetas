package com.veris.conciliacion.batch.aplicacion.corrida;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Porcentaje de cruce del tablero (SCR-002)")
class PorcentajeDeCruceTest {

    @Test
    @DisplayName("CP-050-01-6 Vales conciliados sobre el total de la corrida, con dos decimales y redondeo a la mitad")
    void conDosDecimales() {
        assertThat(PorcentajeDeCruce.de(14, 19)).contains(new BigDecimal("73.68"));
        assertThat(PorcentajeDeCruce.de(1, 8)).contains(new BigDecimal("12.50"));
        assertThat(PorcentajeDeCruce.de(2, 3)).contains(new BigDecimal("66.67"));
        assertThat(PorcentajeDeCruce.de(19, 19)).contains(new BigDecimal("100.00"));
        assertThat(PorcentajeDeCruce.de(0, 19)).contains(new BigDecimal("0.00"));
    }

    @Test
    @DisplayName("CP-050-01-7 Sin vales en la corrida no hay porcentaje")
    void sinVales() {
        assertThat(PorcentajeDeCruce.de(0, 0)).isEmpty();
    }
}
