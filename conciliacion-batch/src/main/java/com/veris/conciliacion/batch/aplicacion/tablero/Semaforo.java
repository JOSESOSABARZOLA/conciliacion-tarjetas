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

    private static final String FALLIDA = "FALLIDA";

    private final int urgencia;

    Semaforo(int urgencia) {
        this.urgencia = urgencia;
    }

    /** Cuanto mayor, antes se muestra la tarjeta. */
    public int urgencia() {
        return urgencia;
    }

    /**
     * @param ultimaCorrida el estado de la última corrida del corte, si la hay
     * @param cuadraLaUltimaCompletada si cuadra la ecuación de control de la última corrida completada, si la hay
     * @param erroresAbiertos los errores del corte que siguen sin resolver
     */
    public static Semaforo de(
            Optional<String> ultimaCorrida, Optional<Boolean> cuadraLaUltimaCompletada, long erroresAbiertos) {
        boolean fallo = ultimaCorrida.filter(FALLIDA::equals).isPresent();
        boolean noCuadra = cuadraLaUltimaCompletada.filter(cuadra -> !cuadra).isPresent();
        if (fallo || noCuadra) {
            return ROJO;
        }
        if (cuadraLaUltimaCompletada.isEmpty() || erroresAbiertos > 0) {
            return AMARILLO;
        }
        return VERDE;
    }
}
