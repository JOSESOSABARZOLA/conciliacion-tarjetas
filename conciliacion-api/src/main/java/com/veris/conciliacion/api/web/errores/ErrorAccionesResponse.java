package com.veris.conciliacion.api.web.errores;

import java.util.List;

/** Lo que pasó con cada error de la acción (OPA-027; contrato 0.9.0-borrador, AP-223). */
public record ErrorAccionesResponse(List<Aplicado> aplicados, List<Rechazado> rechazados) {

    public record Aplicado(long errorId, String estado) {}

    public record Rechazado(long errorId, String quePaso, String porQue) {}
}
