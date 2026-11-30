package com.veris.conciliacion.core.exporterp;

import java.util.List;

/**
 * El archivo al ERP no se puede escribir o no se relee igual (VF-37): no se genera. Los problemas dicen la línea y la
 * columna, sin los valores.
 */
public class ArchivoNoValido extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final List<String> problemas;

    public ArchivoNoValido(List<String> problemas) {
        super("El archivo al ERP no es válido: " + String.join("; ", problemas));
        this.problemas = List.copyOf(problemas);
    }

    public List<String> problemas() {
        return problemas;
    }
}
