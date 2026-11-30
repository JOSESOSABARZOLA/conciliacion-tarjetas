package com.veris.conciliacion.core.calculation;

import com.veris.conciliacion.core.expresiones.EvaluacionFallida;
import com.veris.conciliacion.core.expresiones.Expresion;
import com.veris.conciliacion.core.expresiones.ExpresionNoValida;
import com.veris.conciliacion.core.expresiones.TipoValor;
import com.veris.conciliacion.core.expresiones.Valor;
import com.veris.conciliacion.core.puertos.EvaluadorExpresiones;
import java.util.Map;
import java.util.Optional;

/**
 * Qué vale rechazó el liquidador, según la condición de su pack ({@code calculos.rechazos.condicion}; AP-191, decisión
 * 2). Un vale rechazado no entra en el cruce (DEC-008 §2.4). El núcleo no sabe qué columna ni qué valor es un rechazo:
 * lo dice el pack.
 */
public final class ReglaDeRechazo {

    /** La de un pack sin condición de rechazo: ningún vale es un rechazo. */
    public static final ReglaDeRechazo NINGUNO = new ReglaDeRechazo(Optional.empty());

    private final Optional<Expresion> condicion;

    private ReglaDeRechazo(Optional<Expresion> condicion) {
        this.condicion = condicion;
    }

    /**
     * @throws IllegalArgumentException si la condición no compila, cosa que V10 ya impide en un pack habilitado
     */
    public static ReglaDeRechazo de(EvaluadorExpresiones evaluador, String condicion, Map<String, TipoValor> tipos) {
        try {
            return new ReglaDeRechazo(Optional.of(evaluador.compilar(condicion, tipos)));
        } catch (ExpresionNoValida e) {
            throw new IllegalArgumentException("La condición de rechazo no compila: " + e.getMessage(), e);
        }
    }

    /** Si el vale es un rechazo. Una condición que no se puede evaluar en el vale no lo hace rechazo. */
    public boolean esRechazo(Map<String, Valor> campos) {
        if (condicion.isEmpty()) {
            return false;
        }
        try {
            return condicion.get().cumple(new ContextoDelVoucher(campos));
        } catch (EvaluacionFallida e) {
            return false;
        }
    }
}
