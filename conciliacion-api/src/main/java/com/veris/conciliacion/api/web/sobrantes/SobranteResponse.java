package com.veris.conciliacion.api.web.sobrantes;

import java.time.LocalDate;

/**
 * Un sobrante de la lista (OPA-035; contrato 0.10.0-borrador, AP-225), con su vale y el corte de su error de origen
 * (0.40.0-borrador, AP-536); sin error de origen, el corte y su estado van nulos.
 */
public record SobranteResponse(
        long id,
        LocalDate fecha,
        String valor,
        String bancoLiquidador,
        String textoTransaccion,
        Verificacion verificacion,
        String estado,
        String numeroDiarioAx,
        long transaccionId,
        Long corteId,
        String estadoCorte) {

    /** Las comprobaciones de VF-28 sobre el vale del sobrante. */
    public record Verificacion(boolean sinCruce, boolean sinCuentaPorCobrar, boolean sinPropuestaDebil) {}
}
