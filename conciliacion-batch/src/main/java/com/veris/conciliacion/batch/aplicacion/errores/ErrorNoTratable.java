package com.veris.conciliacion.batch.aplicacion.errores;

/** Un error que no se puede tratar ahora: no existe, su corte está cerrado o su estado ya no lo permite. */
public class ErrorNoTratable extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public ErrorNoTratable(String motivo) {
        super(motivo);
    }
}
