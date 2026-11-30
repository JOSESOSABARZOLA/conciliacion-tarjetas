package com.veris.conciliacion.core.comun;

/** Una transición de estado que la máquina de estados no permite. La API la traduce a {@code 409}. */
public class TransicionInvalida extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public TransicionInvalida(String entidad, Enum<?> desde, Enum<?> hacia) {
        super(entidad + ": no se puede pasar de " + desde + " a " + hacia);
    }
}
