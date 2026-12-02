package com.veris.conciliacion.api.web.sobrantes;

import java.time.LocalDate;

/** Un sobrante de la lista (OPA-035; contrato 0.10.0-borrador, AP-225). */
public record SobranteResponse(
        long id,
        LocalDate fecha,
        String valor,
        String bancoLiquidador,
        String textoTransaccion,
        Verificacion verificacion,
        String estado,
        String numeroDiarioAx) {

    /** Las comprobaciones de VF-28 sobre el vale del sobrante. */
    public record Verificacion(boolean sinCruce, boolean sinCuentaPorCobrar, boolean sinPropuestaDebil) {}
}
