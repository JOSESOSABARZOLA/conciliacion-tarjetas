package com.veris.conciliacion.batch.aplicacion.corrida;

/** Ya hay una corrida en ejecución del mismo banco y corte: no se lanza otra (CA-019-04; {@code ux_corr_en_ejecucion}). */
public class CorridaEnCurso extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public CorridaEnCurso(String banco, long corteId) {
        super("Ya hay una corrida en ejecución de " + banco + " para el corte " + corteId
                + ": espere a que termine (CA-019-04)");
    }
}
