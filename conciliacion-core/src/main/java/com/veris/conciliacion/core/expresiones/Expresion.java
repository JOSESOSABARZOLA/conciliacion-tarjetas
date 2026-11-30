package com.veris.conciliacion.core.expresiones;

/** Una expresión compilada: inmutable y reutilizable para cada registro. */
public interface Expresion {

    /** El tipo del resultado, comprobado al compilar. */
    TipoValor tipo();

    /**
     * El resultado para un registro.
     *
     * @throws EvaluacionFallida si la expresión no se puede evaluar con esos valores
     */
    Valor evaluar(Contexto contexto);

    /**
     * Si una condición se cumple. Una condición que da nulo no se cumple.
     *
     * @throws EvaluacionFallida si el resultado no es verdadero, falso ni nulo
     */
    default boolean cumple(Contexto contexto) {
        Valor resultado = evaluar(contexto);
        if (resultado instanceof Valor.Booleano booleano) {
            return booleano.valor();
        }
        if (resultado == Valor.Nulo.VALOR) {
            return false;
        }
        throw new EvaluacionFallida("La condición no da verdadero ni falso, sino " + resultado.tipo());
    }
}
