package com.veris.conciliacion.core.calculation;

import com.veris.conciliacion.core.expresiones.EvaluacionFallida;
import com.veris.conciliacion.core.expresiones.Expresion;
import com.veris.conciliacion.core.expresiones.ExpresionNoValida;
import com.veris.conciliacion.core.expresiones.TipoValor;
import com.veris.conciliacion.core.expresiones.Valor;
import com.veris.conciliacion.core.puertos.EvaluadorExpresiones;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Las fórmulas del pack que verifica cada vale (DOC-013 §3.3.1), compiladas una vez. Una que no se cumple, o que no se
 * puede evaluar con los valores del vale, queda incumplida: se cuenta en el resultado de la corrida y se alerta
 * (AP-191, decisión 5).
 */
public final class VerificacionDeFormulas {

    private final Map<String, Expresion> formulas = new LinkedHashMap<>();

    /**
     * @throws IllegalArgumentException si una fórmula no compila, cosa que V10 ya impide en un pack habilitado
     */
    public VerificacionDeFormulas(
            EvaluadorExpresiones evaluador, List<Formula> formulas, Map<String, TipoValor> tipos) {
        for (Formula formula : formulas) {
            try {
                this.formulas.put(formula.id(), evaluador.compilar(formula.expresion(), tipos));
            } catch (ExpresionNoValida e) {
                throw new IllegalArgumentException("La fórmula " + formula.id() + " no compila: " + e.getMessage(), e);
            }
        }
    }

    /** Los ids de las fórmulas que el vale no cumple, en el orden del pack. */
    public List<String> incumplidas(Map<String, Valor> campos) {
        ContextoDelVoucher contexto = new ContextoDelVoucher(campos);
        List<String> incumplidas = new ArrayList<>();
        formulas.forEach((id, formula) -> {
            if (!cumple(formula, contexto)) {
                incumplidas.add(id);
            }
        });
        return incumplidas;
    }

    private static boolean cumple(Expresion formula, ContextoDelVoucher contexto) {
        try {
            return formula.cumple(contexto);
        } catch (EvaluacionFallida e) {
            return false;
        }
    }
}
