package com.veris.conciliacion.batch.aplicacion.parametros;

/**
 * Ya hay un pack desplegado con la misma versión y otro contenido ({@code ux_bp_version}). El pack se deshabilita y
 * se avisa (AP-186): hay que subir {@code pack_version}.
 */
public class VersionDePackRepetida extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public VersionDePackRepetida(String packVersion) {
        super("Ya hay un pack desplegado con la versión " + packVersion
                + " y otro contenido: un cambio del pack sube pack_version");
    }
}
