package com.veris.conciliacion.core.pack;

/**
 * Modo del pack (DOC-013 §3.1.2). En borrador, lo que queda por confirmar solo genera avisos; en producción, un
 * campo crítico por confirmar o una expresión sin compilar deshabilitan el pack (V6, V10).
 */
public enum ModoPack {
    BORRADOR,
    PRODUCCION;

    private static final String VALOR_PRODUCCION = "produccion";

    /** El esquema ya restringe el valor a {@code borrador} o {@code produccion}. */
    static ModoPack desdeYaml(String valor) {
        return VALOR_PRODUCCION.equals(valor) ? PRODUCCION : BORRADOR;
    }
}
