package com.veris.conciliacion.api.web.corridas;

/** La corrida lanzada (202 de OPA-013): su avance se consulta en {@code GET /corridas/{id}}. */
public record CorridaCrearResponse(long corridaId, String estado) {}
