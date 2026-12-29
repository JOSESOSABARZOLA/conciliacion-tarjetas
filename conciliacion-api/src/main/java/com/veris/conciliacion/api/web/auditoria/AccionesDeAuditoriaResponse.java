package com.veris.conciliacion.api.web.auditoria;

import java.util.List;

/** Las acciones que se auditan, con su nombre (OPA-095; contrato 0.40.0-borrador, AP-536). */
public record AccionesDeAuditoriaResponse(List<Accion> acciones) {

    public record Accion(String codigo, String descripcion) {}
}
