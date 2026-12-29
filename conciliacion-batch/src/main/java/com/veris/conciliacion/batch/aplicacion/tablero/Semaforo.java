package com.veris.conciliacion.batch.aplicacion.tablero;

import java.util.Optional;

/**
 * Si un liquidador necesita atención en el tablero (SCR-002, CUI-05).
 *
 * <p>Regla provisional mientras VERIS no acuerde la frecuencia y los plazos de cada liquidador (Q-32, G-57): mira la
 * última corrida del corte y sus errores abiertos, no los plazos. El panel la muestra como provisional.
 */
public enum Semaforo {
    VERDE(0),
    AMARILLO(1),
    ROJO(2);

    private final int urgencia;

    Semaforo(int urgencia) {
        this.urgencia = urgencia;
    }

    /** Cuanto mayor, antes se muestra la tarjeta. */
    public int urgencia() {
        return urgencia;
    }

    /** El color de su causa; verde si no hay ninguna. */
    public static Semaforo de(Optional<CausaDelSemaforo> causa) {
        return causa.map(CausaDelSemaforo::semaforo).orElse(VERDE);
    }
}
