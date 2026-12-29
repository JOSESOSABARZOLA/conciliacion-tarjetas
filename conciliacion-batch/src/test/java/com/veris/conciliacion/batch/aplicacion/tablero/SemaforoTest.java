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
        assertThat(semaforo(Optional.of("FALLIDA"), Optional.of(true), 0)).isEqualTo(Semaforo.ROJO);
        assertThat(semaforo(Optional.of("FALLIDA"), Optional.empty(), 0)).isEqualTo(Semaforo.ROJO);
        assertThat(semaforo(Optional.of("COMPLETADA"), Optional.of(false), 0)).isEqualTo(Semaforo.ROJO);
    }

    @Test
    @DisplayName("CP-050-01-3 Amarillo: el corte aún no tiene una corrida completada, o tiene errores abiertos")
    void amarillo() {
        assertThat(semaforo(Optional.empty(), Optional.empty(), 0)).isEqualTo(Semaforo.AMARILLO);
        assertThat(semaforo(Optional.of("EN_EJECUCION"), Optional.empty(), 0)).isEqualTo(Semaforo.AMARILLO);
        assertThat(semaforo(Optional.of("COMPLETADA"), Optional.of(true), 3)).isEqualTo(Semaforo.AMARILLO);
    }

    @Test
    @DisplayName("CP-050-01-4 Verde: la última corrida completada cuadra y no quedan errores abiertos")
    void verde() {
        assertThat(semaforo(Optional.of("COMPLETADA"), Optional.of(true), 0)).isEqualTo(Semaforo.VERDE);
    }

    @Test
    @DisplayName("CP-050-01-5 Primero lo más urgente: rojo, amarillo y verde")
    void urgencia() {
        assertThat(Semaforo.ROJO.urgencia()).isGreaterThan(Semaforo.AMARILLO.urgencia());
        assertThat(Semaforo.AMARILLO.urgencia()).isGreaterThan(Semaforo.VERDE.urgencia());
    }

    @Test
    @DisplayName(
            "CP-050-01-18 El semáforo dice su causa, la más urgente si hay varias, y en verde no la lleva (AP-536)")
    void causa() {
        assertThat(CausaDelSemaforo.de(Optional.of("FALLIDA"), Optional.of(false), 3))
                .contains(CausaDelSemaforo.CORRIDA_FALLIDA);
        assertThat(CausaDelSemaforo.de(Optional.of("COMPLETADA"), Optional.of(false), 3))
                .contains(CausaDelSemaforo.NO_CUADRA);
        assertThat(CausaDelSemaforo.de(Optional.of("EN_EJECUCION"), Optional.empty(), 3))
                .contains(CausaDelSemaforo.SIN_CORRIDA);
        assertThat(CausaDelSemaforo.de(Optional.of("COMPLETADA"), Optional.of(true), 3))
                .contains(CausaDelSemaforo.CON_ERRORES);
        assertThat(CausaDelSemaforo.de(Optional.of("COMPLETADA"), Optional.of(true), 0))
                .isEmpty();
    }

    private static Semaforo semaforo(Optional<String> ultima, Optional<Boolean> cuadra, long errores) {
        return Semaforo.de(CausaDelSemaforo.de(ultima, cuadra, errores));
    }
}
