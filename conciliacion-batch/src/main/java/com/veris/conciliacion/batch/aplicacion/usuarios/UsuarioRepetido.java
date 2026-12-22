package com.veris.conciliacion.batch.aplicacion.usuarios;

/** Ya existe otro usuario con ese correo. */
public class UsuarioRepetido extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public UsuarioRepetido(String motivo) {
        super(motivo);
    }
}
