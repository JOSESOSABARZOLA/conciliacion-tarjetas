package com.veris.conciliacion.core.puertos;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Reloj: la fecha de negocio en la zona de Ecuador (TSK-012; RNF-041)")
class RelojTest {

    @Test
    @DisplayName("CP-RNF041-1 A las 03:00 UTC del 30-nov en Ecuador todavía es 29-nov")
    void fechaDeNegocio() {
        Reloj reloj = () -> Instant.parse("2026-11-30T03:00:00Z");
        assertThat(reloj.hoy()).isEqualTo(LocalDate.of(2026, 11, 29));
    }

    @Test
    @DisplayName("CP-RNF041-2 A las 05:00 UTC ya es el mismo día en Ecuador")
    void mismoDia() {
        Reloj reloj = () -> Instant.parse("2026-11-30T05:00:00Z");
        assertThat(reloj.hoy()).isEqualTo(LocalDate.of(2026, 11, 30));
    }
}
