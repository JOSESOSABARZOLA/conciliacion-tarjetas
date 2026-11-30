package com.veris.conciliacion.core.control;

import java.util.EnumMap;
import java.util.Map;

/**
 * El resultado de la ecuación de control de una corrida, la única fuente de la decisión de cierre y de la validación
 * previa a la exportación (DEC-007).
 *
 * @param terminos lo que suma cada término, todos presentes
 * @param excluidas los registros excluidos del archivo: se guardan, pero no suman (DIN-10)
 * @param total lo que declara el archivo del banco
 * @param procesado la suma de los términos
 * @param cuadraConteo si el procesado tiene tantos vales como el total
 * @param cuadraMonto si el procesado suma lo mismo que el total, al centavo
 */
public record ResultadoDeControl(
        Map<TerminoDeControl, Recuento> terminos,
        Recuento excluidas,
        Recuento total,
        Recuento procesado,
        boolean cuadraConteo,
        boolean cuadraMonto) {

    public ResultadoDeControl {
        terminos = Map.copyOf(new EnumMap<>(terminos));
    }

    public Recuento termino(TerminoDeControl termino) {
        return terminos.get(termino);
    }

    /** Si cuadra en conteo y en monto: si no, la corrida queda observada y no se exporta (CA-024-02). */
    public boolean cuadra() {
        return cuadraConteo && cuadraMonto;
    }

    /** El total del banco menos lo procesado: cero si cuadra. */
    public Recuento diferencia() {
        return total.menos(procesado);
    }
}
