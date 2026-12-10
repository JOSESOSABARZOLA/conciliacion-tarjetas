package com.veris.conciliacion.batch.aplicacion.ingesta;

/** Un archivo que no se puede anular sin cambiar algo ya decidido o sellado (AP-219, AP-321). */
public class ArchivoNoAnulable extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private ArchivoNoAnulable(String mensaje) {
        super(mensaje);
    }

    /** Ya lo usó una corrida completada: cambiaría un resultado sellado (AP-219). */
    public static ArchivoNoAnulable porCorrida(long archivoId) {
        return new ArchivoNoAnulable(
                "El archivo " + archivoId + " ya lo usó una corrida completada: no se puede anular");
    }

    /** Un movimiento suyo, o una liquidación suya, está conciliado con el banco por un cruce confirmado (AP-321). */
    public static ArchivoNoAnulable porCruceConfirmado(long archivoId) {
        return new ArchivoNoAnulable(
                "El archivo " + archivoId
                        + " tiene un cruce bancario confirmado: no se puede anular mientras esa conciliación con el banco siga");
    }
}
