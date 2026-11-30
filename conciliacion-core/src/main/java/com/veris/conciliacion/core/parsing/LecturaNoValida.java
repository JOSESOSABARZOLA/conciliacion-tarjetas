package com.veris.conciliacion.core.parsing;

/**
 * El archivo no se puede leer con su layout: está dañado, tiene fórmulas, otra estructura o demasiadas filas. El archivo
 * se rechaza con este motivo (REH-13; CA-015-03).
 */
public final class LecturaNoValida extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public LecturaNoValida(String motivo) {
        super(motivo);
    }
}
