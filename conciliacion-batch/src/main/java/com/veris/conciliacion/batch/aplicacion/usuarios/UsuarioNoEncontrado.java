package com.veris.conciliacion.batch.aplicacion.usuarios;

/** El usuario no existe o es el técnico SISTEMA, que no se edita. */
public class UsuarioNoEncontrado extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public UsuarioNoEncontrado(String motivo) {
        super(motivo);
    }
}
