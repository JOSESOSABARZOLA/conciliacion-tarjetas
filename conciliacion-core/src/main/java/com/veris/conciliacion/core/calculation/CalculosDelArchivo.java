package com.veris.conciliacion.core.calculation;

import com.veris.conciliacion.core.canonical.Money;
import com.veris.conciliacion.core.expresiones.Valor;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Los cálculos de un vale cuando el liquidador los trae en su archivo, como Diners (DOC-013 §3.3.2): se toman tal cual,
 * sin ninguna tasa, porque ninguna está confirmada (AP-191, decisión 5). Lo que el archivo no trae no se calcula.
 */
public final class CalculosDelArchivo {

    private CalculosDelArchivo() {}

    /**
     * @param campos los campos canónicos del vale, leídos de su registro original
     * @param base el total del vale
     */
    public static List<CalculoDelVoucher> de(Map<String, Valor> campos, Money base) {
        List<CalculoDelVoucher> calculos = new ArrayList<>();
        for (ConceptoDeCalculo concepto : ConceptoDeCalculo.values()) {
            if (campos.get(concepto.campo()) instanceof Valor.Numero numero) {
                calculos.add(new CalculoDelVoucher(concepto, base, Money.exacto(numero.valor())));
            }
        }
        return calculos;
    }
}
