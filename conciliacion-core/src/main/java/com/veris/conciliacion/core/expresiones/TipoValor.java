package com.veris.conciliacion.core.expresiones;

/**
 * El tipo de un valor o de una expresión, comprobado al compilar (DEC-061). {@code DESCONOCIDO} es el de lo que solo
 * se conoce al evaluar, como {@code parametro(...)}.
 */
public enum TipoValor {
    TEXTO,
    NUMERO,
    BOOLEANO,
    FECHA,
    LISTA,
    NULO,
    DESCONOCIDO;

    /** El tipo de un campo canónico de {@code campos-canonicos.yaml}: string, decimal, entero, fecha o enum. */
    public static TipoValor deCampoCanonico(String tipo) {
        return switch (tipo) {
            case "string", "enum" -> TEXTO;
            case "decimal", "entero" -> NUMERO;
            case "fecha" -> FECHA;
            default -> DESCONOCIDO;
        };
    }

    boolean admite(TipoValor otro) {
        return this == otro || this == DESCONOCIDO || otro == DESCONOCIDO;
    }
}
