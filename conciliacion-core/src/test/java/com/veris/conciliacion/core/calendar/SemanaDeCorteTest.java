package com.veris.conciliacion.core.calendar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.DayOfWeek;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Corte provisional por semana (AP-188)")
class SemanaDeCorteTest {

    private static final LocalDate MARTES = LocalDate.of(2026, 11, 24);

    @Test
    @DisplayName("AP-188 Con corte el martes, la semana va del miércoles anterior a ese martes, los dos incluidos")
    void deMiercolesAMartes() {
        assertThat(SemanaDeCorte.que(MARTES, DayOfWeek.TUESDAY))
                .isEqualTo(new SemanaDeCorte(LocalDate.of(2026, 11, 18), MARTES));
        assertThat(SemanaDeCorte.que(LocalDate.of(2026, 11, 18), DayOfWeek.TUESDAY)
                        .hasta())
                .isEqualTo(MARTES);
        assertThat(SemanaDeCorte.que(LocalDate.of(2026, 11, 25), DayOfWeek.TUESDAY))
                .isEqualTo(new SemanaDeCorte(LocalDate.of(2026, 11, 25), LocalDate.of(2026, 12, 1)));
    }

    @Test
    @DisplayName("AP-188 La semana contiene sus dos extremos y nada fuera de ellos")
    void contiene() {
        SemanaDeCorte semana = SemanaDeCorte.que(MARTES, DayOfWeek.TUESDAY);

        assertThat(semana.contiene(LocalDate.of(2026, 11, 18))).isTrue();
        assertThat(semana.contiene(MARTES)).isTrue();
        assertThat(semana.contiene(LocalDate.of(2026, 11, 17))).isFalse();
        assertThat(semana.contiene(LocalDate.of(2026, 11, 25))).isFalse();
    }

    @Test
    @DisplayName("AP-188 Un corte semanal tiene siempre 7 días")
    void sieteDias() {
        assertThatThrownBy(() -> new SemanaDeCorte(LocalDate.of(2026, 11, 18), LocalDate.of(2026, 11, 23)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
