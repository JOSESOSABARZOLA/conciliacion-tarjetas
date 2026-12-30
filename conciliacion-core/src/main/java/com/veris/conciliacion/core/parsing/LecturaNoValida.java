package com.veris.conciliacion.core.parsing;

import com.veris.conciliacion.core.parsing.ResultadoNormalizacion.Anotacion;
import java.util.List;

/**
 * El archivo no se puede leer con su layout: está dañado, tiene fórmulas, otra estructura o demasiadas filas. El archivo
 * se rechaza con este motivo (REH-13; CA-015-03).
 */
public final class LecturaNoValida extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final transient List<Anotacion> filas;

    public LecturaNoValida(String motivo) {
        this(motivo, List.of());
    }

    /** @param filas las filas que hay que revisar, con su motivo (AP-541) */
    public LecturaNoValida(String motivo, List<Anotacion> filas) {
        super(motivo);
        this.filas = List.copyOf(filas);
    }

    /** Las filas que hay que revisar, en orden; vacía si el motivo no es de unas filas. */
    public List<Anotacion> filas() {
        return filas == null ? List.of() : filas;
    }
}
