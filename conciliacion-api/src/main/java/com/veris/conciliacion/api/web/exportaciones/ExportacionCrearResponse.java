package com.veris.conciliacion.api.web.exportaciones;

import java.util.List;
import java.util.UUID;

/** Lo generado (201 de OPA-040). {@code totalValor} es {@code Dinero}: texto con dos decimales. */
public record ExportacionCrearResponse(UUID grupoExport, List<Archivo> archivos) {

    public record Archivo(
            long id, String plantilla, String nombre, int totalLineas, String totalValor, String hash, String estado) {}
}
