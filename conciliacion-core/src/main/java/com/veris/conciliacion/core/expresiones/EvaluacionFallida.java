package com.veris.conciliacion.core.expresiones;

/**
 * Una expresión compilada que no se puede evaluar con los valores de un registro, por ejemplo una suma con un campo
 * vacío. El registro queda observado; nunca se calcula a medias (DEC-061 p. 4).
 */
public class EvaluacionFallida extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public EvaluacionFallida(String mensaje) {
        super(mensaje);
    }
}
