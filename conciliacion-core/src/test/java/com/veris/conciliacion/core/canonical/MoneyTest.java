package com.veris.conciliacion.core.canonical;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("Money: importes exactos con 2 decimales (TSK-012; RNF-040)")
class MoneyTest {

    @Test
    @DisplayName("CP-RNF040-1 Desde texto y sin coma flotante: 10.5 es 10,50")
    void desdeTexto() {
        assertThat(Money.de("10.5").valor()).isEqualByComparingTo("10.50").hasScaleOf(2);
        assertThat(Money.de("7")).hasToString("7.00");
        assertThat(Money.de("-3.25").esNegativo()).isTrue();
    }

    @Test
    @DisplayName("CP-RNF040-2 Sumar y restar son exactos al centavo: 0.10 + 0.20 es 0.30")
    void sumaExacta() {
        assertThat(Money.de("0.10").mas(Money.de("0.20"))).isEqualTo(Money.de("0.30"));
        assertThat(Money.de("100.00").menos(Money.de("3.00"))).isEqualTo(Money.de("97.00"));
        assertThat(Money.de("5.00").negado()).isEqualTo(Money.de("-5.00"));
        assertThat(Money.CERO.mas(Money.de("0.01")).menos(Money.de("0.01")).esCero())
                .isTrue();
    }

    @Test
    @DisplayName("CP-RNF040-3 Más de 2 decimales sin un redondeo explícito se rechaza")
    void masDeDosDecimales() {
        assertThatThrownBy(() -> Money.de("10.005"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("más de 2 decimales");
        assertThat(Money.exacto(new BigDecimal("10.500"))).isEqualTo(Money.de("10.50"));
    }

    @Test
    @DisplayName("CP-RNF040-4 El redondeo lleva su modo: 2.345 es 2.35 con HALF_UP y 2.34 con HALF_EVEN")
    void redondeoExplicito() {
        assertThat(Money.redondeado(new BigDecimal("2.345"), RoundingMode.HALF_UP))
                .isEqualTo(Money.de("2.35"));
        assertThat(Money.redondeado(new BigDecimal("2.345"), RoundingMode.HALF_EVEN))
                .isEqualTo(Money.de("2.34"));
        assertThat(Money.de("100.00").por(new BigDecimal("0.12"), RoundingMode.HALF_UP))
                .isEqualTo(Money.de("12.00"));
        assertThat(Money.de("33.33").por(new BigDecimal("0.015"), RoundingMode.HALF_UP))
                .isEqualTo(Money.de("0.50"));
    }

    @ParameterizedTest(name = "CP-RNF040-5 «{0}» no es un importe")
    @ValueSource(strings = {"1e3", "1,50", " 1.00", "", "1.", ".5", "abc", "+1.00", "1.0.0"})
    void textoQueNoEsImporte(String texto) {
        assertThatThrownBy(() -> Money.de(texto)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("CP-RNF040-6 Se ordenan por su valor; el cero y los negativos se reconocen")
    void orden() {
        assertThat(Money.de("1.00")).isLessThan(Money.de("1.01"));
        assertThat(Money.de("-0.01")).isLessThan(Money.CERO);
        assertThat(Money.de("0.00").esCero()).isTrue();
        assertThat(Money.de("0.01").esNegativo()).isFalse();
    }

    @Test
    @DisplayName("CP-RNF040-7 Un importe con una escala distinta de 2 no se construye")
    void escalaDistinta() {
        assertThatThrownBy(() -> new Money(new BigDecimal("1.5"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Money(new BigDecimal("1.505"))).isInstanceOf(IllegalArgumentException.class);
        assertThat(Money.de("1000")).hasToString("1000.00");
    }
}
