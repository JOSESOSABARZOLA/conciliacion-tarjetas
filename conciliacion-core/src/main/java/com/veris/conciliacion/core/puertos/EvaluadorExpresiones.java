package com.veris.conciliacion.core.puertos;

import com.veris.conciliacion.core.expresiones.Expresion;
import com.veris.conciliacion.core.expresiones.TipoValor;
import java.util.Map;

/**
 * Puerto del evaluador de las expresiones de los packs (DEC-008, DEC-009). Lo implementa el propio núcleo con una
 * gramática cerrada (DEC-061): sin tipos, constructores, reflexión ni llamadas a métodos.
 */
public interface EvaluadorExpresiones {

    /**
     * Compila una expresión; no la evalúa.
     *
     * @param campos los campos que puede usar y su tipo
     * @throws com.veris.conciliacion.core.expresiones.ExpresionNoValida si no compila
     */
    Expresion compilar(String texto, Map<String, TipoValor> campos);
}
