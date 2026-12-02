package com.veris.conciliacion.batch.aplicacion.parametros;

/** Dos versiones de reglas de liquidadores distintos, o una de liquidador y otra del pack común (AP-231). */
public class ReglasNoComparables extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public ReglasNoComparables(String mensaje) {
        super(mensaje);
    }
}
