package com.veris.conciliacion.batch.aplicacion.ingesta;

/** Un archivo que ya usó una corrida completada no se anula: cambiaría un resultado sellado (AP-219). */
public class ArchivoNoAnulable extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public ArchivoNoAnulable(long archivoId) {
        super("El archivo " + archivoId + " ya lo usó una corrida completada: no se puede anular");
    }
}
