package com.veris.conciliacion.batch.aplicacion.tablero;

import java.util.Optional;

/** Por qué el semáforo de un liquidador no está en verde (SCR-002; AP-536), de la más urgente a la menos. */
public enum CausaDelSemaforo {
    /** La última corrida falló. */
    CORRIDA_FALLIDA(Semaforo.ROJO),
    /** La ecuación de control de la última corrida completada no cuadra. */
    NO_CUADRA(Semaforo.ROJO),
    /** El corte aún no tiene una corrida completada. */
    SIN_CORRIDA(Semaforo.AMARILLO),
    /** Quedan errores abiertos. */
    CON_ERRORES(Semaforo.AMARILLO);

    private static final String FALLIDA = "FALLIDA";

    private final Semaforo semaforo;

    CausaDelSemaforo(Semaforo semaforo) {
        this.semaforo = semaforo;
    }

    /** El color que le corresponde. */
    public Semaforo semaforo() {
        return semaforo;
    }

    /**
     * @param ultimaCorrida el estado de la última corrida del corte, si la hay
     * @param cuadraLaUltimaCompletada si cuadra la ecuación de control de la última corrida completada, si la hay
     * @param erroresAbiertos los errores del corte que siguen sin resolver
     * @return la primera que se cumple; vacía si no hay nada que atender
     */
    public static Optional<CausaDelSemaforo> de(
            Optional<String> ultimaCorrida, Optional<Boolean> cuadraLaUltimaCompletada, long erroresAbiertos) {
        if (ultimaCorrida.filter(FALLIDA::equals).isPresent()) {
            return Optional.of(CORRIDA_FALLIDA);
        }
        if (cuadraLaUltimaCompletada.filter(cuadra -> !cuadra).isPresent()) {
            return Optional.of(NO_CUADRA);
        }
        if (cuadraLaUltimaCompletada.isEmpty()) {
            return Optional.of(SIN_CORRIDA);
        }
        return erroresAbiertos > 0 ? Optional.of(CON_ERRORES) : Optional.empty();
    }
}
