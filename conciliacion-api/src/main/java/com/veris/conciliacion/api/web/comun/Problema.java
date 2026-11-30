package com.veris.conciliacion.api.web.comun;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

/**
 * El error de la API (RFC 9457 con los campos de DOC-015 §5.4.2; PAP-09). {@code codigo} es para la lógica del panel y
 * nunca se muestra; {@code quePaso}, {@code porQue} y {@code queHacer} son para la persona.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Problema(
        int status,
        String codigo,
        String quePaso,
        String porQue,
        String queHacer,
        List<Detalle> detalles,
        String requestId,
        Instant timestamp) {

    /** Un campo de la petición que no es válido. */
    public record Detalle(String campo, String mensaje) {}
}
