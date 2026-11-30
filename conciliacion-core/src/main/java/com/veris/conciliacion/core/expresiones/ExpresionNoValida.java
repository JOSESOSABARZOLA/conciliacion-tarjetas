package com.veris.conciliacion.core.expresiones;

/** Una expresión que no compila: sintaxis, un campo que no es canónico, una función fuera de la lista o tipos que no casan. */
public class ExpresionNoValida extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final int posicion;

    public ExpresionNoValida(String mensaje, int posicion) {
        super(mensaje + (posicion >= 0 ? " (posición " + (posicion + 1) + ")" : ""));
        this.posicion = posicion;
    }

    /** Posición del error dentro de la expresión, desde 0; negativa si se refiere a toda la expresión. */
    public int posicion() {
        return posicion;
    }
}
