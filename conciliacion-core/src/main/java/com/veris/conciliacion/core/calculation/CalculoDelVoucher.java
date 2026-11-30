package com.veris.conciliacion.core.calculation;

import com.veris.conciliacion.core.canonical.Money;

/**
 * Un cálculo de un vale.
 *
 * @param concepto qué es
 * @param base sobre qué importe se calcula: el total del vale
 * @param valor cuánto es
 */
public record CalculoDelVoucher(ConceptoDeCalculo concepto, Money base, Money valor) {}
