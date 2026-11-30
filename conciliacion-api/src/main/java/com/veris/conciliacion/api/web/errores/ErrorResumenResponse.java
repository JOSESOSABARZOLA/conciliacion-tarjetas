package com.veris.conciliacion.api.web.errores;

import java.util.List;

/**
 * Los errores de un corte por motivo (OPA-020; CA-036-02). {@code accionSugerida} va nula: el texto de cada motivo no
 * está redactado.
 */
public record ErrorResumenResponse(long pendientes, long resueltos, List<PorMotivo> porMotivo) {

    public record PorMotivo(String motivo, String etiqueta, long cantidad, String monto, String accionSugerida) {}
}
