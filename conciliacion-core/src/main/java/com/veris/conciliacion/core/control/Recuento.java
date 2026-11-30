package com.veris.conciliacion.core.control;

import com.veris.conciliacion.core.canonical.Money;
import java.util.Objects;

/**
 * Cuántos vales y cuánto suman, exacto al centavo (RNF-040). En una diferencia, los dos pueden ser negativos.
 *
 * @param conteo número de vales
 * @param monto su importe total
 */
public record Recuento(long conteo, Money monto) {

    public static final Recuento CERO = new Recuento(0, Money.CERO);

    public Recuento {
        Objects.requireNonNull(monto, "monto");
    }

    public Recuento mas(Recuento otro) {
        return new Recuento(conteo + otro.conteo, monto.mas(otro.monto));
    }

    public Recuento menos(Recuento otro) {
        return new Recuento(conteo - otro.conteo, monto.menos(otro.monto));
    }
}
