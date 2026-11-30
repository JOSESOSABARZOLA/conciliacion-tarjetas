package com.veris.conciliacion.api.web.comun;

import java.util.List;

/** Un error que la API responde tal cual, con su estado HTTP, su código del catálogo y su texto. */
public class ErrorDeLaApi extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final int status;
    private final String codigo;
    private final transient List<Problema.Detalle> detalles;

    public ErrorDeLaApi(int status, String codigo, String quePaso, List<Problema.Detalle> detalles) {
        super(quePaso);
        this.status = status;
        this.codigo = codigo;
        this.detalles = List.copyOf(detalles);
    }

    public ErrorDeLaApi(int status, String codigo, String quePaso) {
        this(status, codigo, quePaso, List.of());
    }

    /** 400 por un campo concreto de la petición. */
    public static ErrorDeLaApi campoNoValido(String campo, String mensaje) {
        return new ErrorDeLaApi(
                400, "PETICION_INVALIDA", "La petición no es válida", List.of(new Problema.Detalle(campo, mensaje)));
    }

    public static ErrorDeLaApi noEncontrado(String quePaso) {
        return new ErrorDeLaApi(404, "RECURSO_NO_ENCONTRADO", quePaso);
    }

    public int status() {
        return status;
    }

    public String codigo() {
        return codigo;
    }

    public List<Problema.Detalle> detalles() {
        return detalles;
    }
}
