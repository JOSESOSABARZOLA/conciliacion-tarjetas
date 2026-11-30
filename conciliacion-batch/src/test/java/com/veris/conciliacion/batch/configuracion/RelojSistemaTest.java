package com.veris.conciliacion.batch.configuracion;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Reloj del sistema (TSK-012)")
class RelojSistemaTest {

    @Test
    @DisplayName("CP-RNF041-3 Da el instante del reloj en UTC y la fecha de negocio de Ecuador")
    void instanteYFecha() {
        Instant instante = Instant.parse("2026-12-01T02:30:00Z");
        RelojSistema reloj = new RelojSistema(Clock.fixed(instante, ZoneOffset.UTC));

        assertThat(reloj.ahora()).isEqualTo(instante);
        assertThat(reloj.hoy()).isEqualTo(LocalDate.of(2026, 11, 30));
    }
}
