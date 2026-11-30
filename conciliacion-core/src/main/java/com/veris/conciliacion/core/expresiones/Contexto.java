package com.veris.conciliacion.core.expresiones;

import java.time.LocalDate;

/** Lo que una expresión puede leer al evaluarse: los campos del registro, los parámetros y el calendario hábil. */
public interface Contexto {

    /** El valor del campo canónico en el registro, o {@link Valor.Nulo} si está vacío. */
    Valor campo(String nombre);

    /**
     * El valor de un parámetro de negocio (D-9).
     *
     * @throws EvaluacionFallida si el parámetro no existe
     */
    Valor parametro(String clave);

    /** Si la fecha es día hábil, con los feriados del pack común. */
    boolean esDiaHabil(LocalDate fecha);
}
