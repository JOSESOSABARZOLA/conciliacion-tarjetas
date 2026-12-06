package com.veris.conciliacion.core.calculation;

import com.veris.conciliacion.core.canonical.Money;

/**
 * Lo que el liquidador deposita en el banco por una liquidación, y por tanto lo que se espera encontrar en el estado de
 * cuenta (DIN-15): el valor a pagar de sus vales menos las retenciones que el liquidador hace por cuenta del comercio,
 * la de IVA y la de renta. Así lo calcula hoy la analista (PM-02, AP-260). Los rechazados no entran en las sumas.
 */
public final class ValorDepositado {

    private ValorDepositado() {}

    /**
     * Las sumas de los vales de una liquidación.
     *
     * @param valorAPagar el valor a pagar ({@code valor_pago}), ya sin la comisión
     * @param retencionIva la retención de IVA ({@code iva}; concepto de cálculo IVA)
     * @param retencionRenta la retención de renta ({@code retencion_renta}; concepto de cálculo RENTA)
     */
    public record Sumas(Money valorAPagar, Money retencionIva, Money retencionRenta) {}

    public static Money de(Sumas sumas) {
        return sumas.valorAPagar().menos(sumas.retencionIva()).menos(sumas.retencionRenta());
    }
}
