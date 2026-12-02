package com.veris.conciliacion.api.web.auditoria;

import java.time.OffsetDateTime;

/** Esquema {@code EventoDeAuditoria}. */
public record EventoDeAuditoriaResponse(
        long id,
        OffsetDateTime createdAt,
        String usuario,
        Long bancoId,
        String accion,
        String accionDescripcion,
        String tabla,
        Long registroId) {}
