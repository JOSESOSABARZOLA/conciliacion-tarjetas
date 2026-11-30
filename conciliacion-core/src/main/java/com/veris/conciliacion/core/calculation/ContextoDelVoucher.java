package com.veris.conciliacion.core.calculation;

import com.veris.conciliacion.core.expresiones.Contexto;
import com.veris.conciliacion.core.expresiones.EvaluacionFallida;
import com.veris.conciliacion.core.expresiones.Valor;
import java.time.LocalDate;
import java.util.Map;

/** Los campos de un vale para evaluar una regla del pack. Las reglas de un vale no usan parámetros ni calendario. */
final class ContextoDelVoucher implements Contexto {

    private final Map<String, Valor> campos;

    ContextoDelVoucher(Map<String, Valor> campos) {
        this.campos = campos;
    }

    @Override
    public Valor campo(String nombre) {
        return campos.getOrDefault(nombre, Valor.Nulo.VALOR);
    }

    @Override
    public Valor parametro(String clave) {
        throw new EvaluacionFallida("Las reglas del vale no usan parámetros: '" + clave + "'");
    }

    @Override
    public boolean esDiaHabil(LocalDate fecha) {
        throw new EvaluacionFallida("Las reglas del vale no usan el calendario hábil");
    }
}
