package com.veris.conciliacion.batch.aplicacion.tablero;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Semáforo del tablero, regla provisional (SCR-002, Q-32)")
class SemaforoTest {

    @Test
    @DisplayName("CP-050-01-2 Rojo: la última corrida falló o la última completada no cuadra")
    void rojo() {
        assertThat(Semaforo.de(Optional.of("FALLIDA"), Optional.of(true), 0)).isEqualTo(Semaforo.ROJO);
        assertThat(Semaforo.de(Optional.of("FALLIDA"), Optional.empty(), 0)).isEqualTo(Semaforo.ROJO);
        assertThat(Semaforo.de(Optional.of("COMPLETADA"), Optional.of(false), 0))
                .isEqualTo(Semaforo.ROJO);
    }

    @Test
    @DisplayName("CP-050-01-3 Amarillo: el corte aún no tiene una corrida completada, o tiene errores abiertos")
    void amarillo() {
        assertThat(Semaforo.de(Optional.empty(), Optional.empty(), 0)).isEqualTo(Semaforo.AMARILLO);
        assertThat(Semaforo.de(Optional.of("EN_EJECUCION"), Optional.empty(), 0))
                .isEqualTo(Semaforo.AMARILLO);
        assertThat(Semaforo.de(Optional.of("COMPLETADA"), Optional.of(true), 3)).isEqualTo(Semaforo.AMARILLO);
    }

    @Test
    @DisplayName("CP-050-01-4 Verde: la última corrida completada cuadra y no quedan errores abiertos")
    void verde() {
        assertThat(Semaforo.de(Optional.of("COMPLETADA"), Optional.of(true), 0)).isEqualTo(Semaforo.VERDE);
    }

    @Test
    @DisplayName("CP-050-01-5 Primero lo más urgente: rojo, amarillo y verde")
    void urgencia() {
        assertThat(Semaforo.ROJO.urgencia()).isGreaterThan(Semaforo.AMARILLO.urgencia());
        assertThat(Semaforo.AMARILLO.urgencia()).isGreaterThan(Semaforo.VERDE.urgencia());
    }
}
