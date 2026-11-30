package com.veris.conciliacion.core.control;

import java.util.EnumMap;
import java.util.Map;

/**
 * La ecuación de control de una corrida, exacta al centavo (RB-4, RB-29, DIN-22, DIN-23): lo que declara el archivo
 * del banco es igual a la suma de los términos (DEC-007). Se calcula aquí, en el núcleo, y en ningún otro sitio.
 */
public final class EcuacionDeControl {

    private EcuacionDeControl() {}

    /**
     * @param terminos lo que suma cada término; uno que falta cuenta como cero
     * @param excluidas los registros excluidos, que no suman
     * @param total lo que declara el archivo del banco
     */
    public static ResultadoDeControl calcular(
            Map<TerminoDeControl, Recuento> terminos, Recuento excluidas, Recuento total) {
        Map<TerminoDeControl, Recuento> completos = new EnumMap<>(TerminoDeControl.class);
        Recuento procesado = Recuento.CERO;
        for (TerminoDeControl termino : TerminoDeControl.values()) {
            Recuento recuento = terminos.getOrDefault(termino, Recuento.CERO);
            completos.put(termino, recuento);
            procesado = procesado.mas(recuento);
        }
        return new ResultadoDeControl(
                completos,
                excluidas,
                total,
                procesado,
                procesado.conteo() == total.conteo(),
                procesado.monto().compareTo(total.monto()) == 0);
    }
}
