package com.veris.conciliacion.batch.aplicacion.corrida;

/** Una corrida que no se puede lanzar, con el motivo que se le muestra a quien la lanza. */
public class LanzamientoNoValido extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public LanzamientoNoValido(String motivo) {
        super(motivo);
    }
}
