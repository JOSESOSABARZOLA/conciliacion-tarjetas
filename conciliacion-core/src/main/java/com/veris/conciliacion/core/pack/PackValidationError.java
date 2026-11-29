package com.veris.conciliacion.core.pack;

/**
 * Un hallazgo de la validación de un pack (DOC-013 §3.2.2). Si es bloqueante, deshabilita el pack; si no, es un
 * aviso del lint (DOC-013 §3.1.7).
 *
 * @param archivo ruta del archivo relativa a {@code config/}, por ejemplo {@code banks/<id>/matching.yaml}
 * @param jsonPointer ubicación dentro del archivo, como JSON Pointer; vacía si se refiere al archivo entero
 * @param reglaId validación que lo produce: V1 a V12, o VF-20
 * @param mensaje qué está mal, en español
 * @param bloqueante {@code true} si deshabilita el pack
 */
public record PackValidationError(
        String archivo, String jsonPointer, String reglaId, String mensaje, boolean bloqueante) {}
