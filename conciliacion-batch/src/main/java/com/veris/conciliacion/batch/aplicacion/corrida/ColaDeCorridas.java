package com.veris.conciliacion.batch.aplicacion.corrida;

import java.util.Optional;

/**
 * Las corridas que esperan su turno porque ya corren todas las que se permiten a la vez (OPT-14): quien lanzó una lo
 * sabe por su progreso, con su posición y cuántas corren (AP-391).
 */
public interface ColaDeCorridas {

    /**
     * El turno de una corrida que espera.
     *
     * @param posicion su lugar en la cola, desde 1: la primera entra en cuanto termina una de las que corren
     * @param corriendo cuántas corridas corren ahora
     */
    record Turno(int posicion, int corriendo) {}

    /** Su turno si la corrida espera en la cola; vacío si ya corre, ya terminó o no se lanzó. */
    Optional<Turno> turno(long corridaId);
}
