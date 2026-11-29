package com.veris.conciliacion.core.pack;

import java.util.ArrayList;
import java.util.List;

/** Los errores y avisos de un pack mientras se valida. Las rutas de archivo se dan relativas a {@code config/}. */
final class Hallazgos {

    private final String prefijo;
    private final List<PackValidationError> errores = new ArrayList<>();
    private final List<PackValidationError> avisos = new ArrayList<>();

    Hallazgos(String prefijo) {
        this.prefijo = prefijo;
    }

    void error(String regla, String archivo, String jsonPointer, String mensaje) {
        errores.add(new PackValidationError(prefijo + archivo, jsonPointer, regla, mensaje, true));
    }

    /** Un error que está en un archivo de otro pack, con su ruta completa relativa a {@code config/}. */
    void errorEn(String archivoCompleto, String regla, String jsonPointer, String mensaje) {
        errores.add(new PackValidationError(archivoCompleto, jsonPointer, regla, mensaje, true));
    }

    /** Un aviso que está en un archivo de otro pack, con su ruta completa relativa a {@code config/}. */
    void avisoEn(String archivoCompleto, String regla, String jsonPointer, String mensaje) {
        avisos.add(new PackValidationError(archivoCompleto, jsonPointer, regla, mensaje, false));
    }

    void aviso(String regla, String archivo, String jsonPointer, String mensaje) {
        avisos.add(new PackValidationError(prefijo + archivo, jsonPointer, regla, mensaje, false));
    }

    boolean hayErrores() {
        return !errores.isEmpty();
    }

    List<PackValidationError> errores() {
        return List.copyOf(errores);
    }

    List<PackValidationError> avisos() {
        return List.copyOf(avisos);
    }
}
