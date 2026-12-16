package com.veris.conciliacion.api.web.corridas;

/**
 * La corrida lanzada (202 de OPA-013): su avance se consulta en {@code GET /corridas/{id}}. Si ya corren todas las que se
 * permiten a la vez, queda en cola: {@code enCola} es verdadero y dice su posición y cuántas corren (AP-391).
 */
public record CorridaCrearResponse(
        long corridaId, String estado, boolean enCola, Integer posicionEnCola, Integer corriendo) {}
