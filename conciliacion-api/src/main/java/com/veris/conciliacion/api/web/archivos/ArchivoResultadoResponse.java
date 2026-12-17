package com.veris.conciliacion.api.web.archivos;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;
import java.util.List;

/** Un archivo repetido o rechazado (200 de OPA-006): no se procesa, y se dice por qué; de un ZIP, también el de cada archivo. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ArchivoResultadoResponse(
        String estado,
        Long archivoOriginalId,
        OffsetDateTime cargadoAt,
        String quePaso,
        String porQue,
        String queHacer,
        List<ArchivoRechazadoResponse> rechazados) {

    static ArchivoResultadoResponse duplicado(long originalId, OffsetDateTime cargadoAt) {
        return new ArchivoResultadoResponse("DUPLICADO", originalId, cargadoAt, null, null, null, null);
    }

    static ArchivoResultadoResponse rechazado(String nombre, String motivo, List<ArchivoRechazadoResponse> rechazados) {
        return new ArchivoResultadoResponse(
                "RECHAZADO",
                null,
                null,
                "No se aceptó el archivo " + nombre,
                motivo,
                "Corrija el archivo, o pida uno correcto a quien lo envía, y cárguelo de nuevo",
                rechazados);
    }
}
