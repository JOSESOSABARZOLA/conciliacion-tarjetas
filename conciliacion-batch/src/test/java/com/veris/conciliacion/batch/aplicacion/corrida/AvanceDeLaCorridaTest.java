package com.veris.conciliacion.batch.aplicacion.corrida;

import static org.assertj.core.api.Assertions.assertThat;

import com.veris.conciliacion.batch.aplicacion.corrida.AvanceDelPaso.AvanceLeido;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Avance de la corrida (OPA-016, AP-221)")
class AvanceDeLaCorridaTest {

    private static final Instant INICIO = Instant.parse("2026-12-01T15:00:00Z");

    @Test
    @DisplayName("CP-026-01-3 El porcentaje redondea hacia abajo y no llega a 100 hasta que el paso termina")
    void porcentajeHaciaAbajo() {
        assertThat(CorridaQueryService.porcentaje(1, 3, false)).isEqualTo(33);
        assertThat(CorridaQueryService.porcentaje(2, 3, false)).isEqualTo(66);
        assertThat(CorridaQueryService.porcentaje(199, 200, false)).isEqualTo(99);
        assertThat(CorridaQueryService.porcentaje(200, 200, false)).isEqualTo(99);
        assertThat(CorridaQueryService.porcentaje(200, 200, true)).isEqualTo(100);
        assertThat(CorridaQueryService.porcentaje(0, 0, false)).isZero();
        assertThat(CorridaQueryService.porcentaje(0, 0, true)).isEqualTo(100);
    }

    @Test
    @DisplayName("CP-026-01-4 El tiempo que falta se extrapola de lo que tardó lo procesado, y no hay estimación sin"
            + " nada procesado")
    void estimacion() {
        assertThat(CorridaQueryService.eta(avance(250, 1000, 30))).contains(90);
        assertThat(CorridaQueryService.eta(avance(1000, 1000, 30))).contains(0);
        assertThat(CorridaQueryService.eta(avance(0, 1000, 30))).isEmpty();
        assertThat(CorridaQueryService.eta(new AvanceLeido("CRUZAR", false, 5, 10, Optional.empty(), Optional.empty())))
                .isEmpty();
    }

    private static AvanceLeido avance(int procesados, int total, long segundos) {
        return new AvanceLeido(
                "CRUZAR", false, procesados, total, Optional.of(INICIO), Optional.of(INICIO.plusSeconds(segundos)));
    }
}
