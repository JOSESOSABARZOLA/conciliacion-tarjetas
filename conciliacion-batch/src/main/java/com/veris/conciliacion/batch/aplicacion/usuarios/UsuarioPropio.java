package com.veris.conciliacion.batch.aplicacion.usuarios;

/** El administrador intenta desactivarse o quitarse su propio rol. */
public class UsuarioPropio extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public UsuarioPropio(String motivo) {
        super(motivo);
    }
}
