package com.veris.conciliacion.core.calculation;

/**
 * Una fórmula del pack que tiene que cumplir cada vale, como DIN-14.
 *
 * @param id su identificador en el pack
 * @param expresion la condición, en la gramática del evaluador (DEC-009, DEC-061)
 */
public record Formula(String id, String expresion) {}
