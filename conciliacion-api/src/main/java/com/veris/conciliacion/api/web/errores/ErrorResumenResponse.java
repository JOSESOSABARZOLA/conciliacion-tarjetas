package com.veris.conciliacion.api.web.errores;

import java.util.List;

/** Los errores de un corte por motivo, con qué hacer con cada uno (OPA-025; CA-036-02; texto provisional, AP-223). */
public record ErrorResumenResponse(long pendientes, long resueltos, List<PorMotivo> porMotivo) {

    public record PorMotivo(
            String motivo,
            String etiqueta,
            long cantidad,
            String monto,
            String accionSugerida,
            List<PorCausa> causas) {}

    /** Cuántos errores «Sin registro» hay de cada causa (AP-405). */
    public record PorCausa(String causa, String etiqueta, long cantidad) {}
}
