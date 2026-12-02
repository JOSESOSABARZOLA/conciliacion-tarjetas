package com.veris.conciliacion.api.web.auditoria;

import java.time.OffsetDateTime;
import java.util.Map;
import tools.jackson.databind.JsonNode;

/** Esquema {@code DetalleDeEventoDeAuditoria}: {@code antes} y {@code despues}, el JSON guardado o nulo. */
public record DetalleDeEventoResponse(
        long id,
        OffsetDateTime createdAt,
        String usuario,
        Long bancoId,
        String accion,
        String accionDescripcion,
        String tabla,
        Long registroId,
        JsonNode antes,
        JsonNode despues,
        Map<String, String> contexto) {}
