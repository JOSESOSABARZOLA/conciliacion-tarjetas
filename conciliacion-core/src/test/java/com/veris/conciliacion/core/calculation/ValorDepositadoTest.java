package com.veris.conciliacion.core.calculation;

import static org.assertj.core.api.Assertions.assertThat;

import com.veris.conciliacion.core.canonical.Money;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Lo que el liquidador deposita en el banco por una liquidación (DIN-15)")
class ValorDepositadoTest {

    @Test
    @DisplayName("CP-041-03-6 Es el valor a pagar menos la retención de IVA y la retención de renta (PM-02)")
    void netoMenosRetenciones() {
        ValorDepositado.Sumas sumas =
                new ValorDepositado.Sumas(Money.de("1000.00"), Money.de("12.60"), Money.de("8.40"));

        assertThat(ValorDepositado.de(sumas)).isEqualTo(Money.de("979.00"));
    }

    @Test
    @DisplayName("CP-041-03-7 Sin retenciones, es el valor a pagar, al centavo")
    void sinRetenciones() {
        ValorDepositado.Sumas sumas = new ValorDepositado.Sumas(Money.de("2065.12"), Money.CERO, Money.CERO);

        assertThat(ValorDepositado.de(sumas)).isEqualTo(Money.de("2065.12"));
    }

    @Test
    @DisplayName("CP-041-03-8 Las retenciones se restan al centavo, sin redondear")
    void alCentavo() {
        ValorDepositado.Sumas sumas = new ValorDepositado.Sumas(Money.de("0.03"), Money.de("0.01"), Money.de("0.01"));

        assertThat(ValorDepositado.de(sumas)).isEqualTo(Money.de("0.01"));
    }
}
