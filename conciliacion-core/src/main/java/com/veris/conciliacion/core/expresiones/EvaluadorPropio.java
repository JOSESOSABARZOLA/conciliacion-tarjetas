package com.veris.conciliacion.core.expresiones;

import com.veris.conciliacion.core.puertos.EvaluadorExpresiones;
import java.util.Map;

/**
 * El evaluador propio del núcleo (DEC-009, opción A), con la gramática de DEC-061. Compila a un árbol inmutable con
 * los tipos comprobados; no hay reflexión, tipos, constructores ni llamadas a métodos.
 */
public final class EvaluadorPropio implements EvaluadorExpresiones {

    /** Una regla de un pack es corta: una expresión más larga indica un error o un abuso. */
    public static final int LONGITUD_MAXIMA = 2000;

    @Override
    public Expresion compilar(String texto, Map<String, TipoValor> campos) {
        if (texto == null || texto.isBlank()) {
            throw new ExpresionNoValida("La expresión está vacía", -1);
        }
        if (texto.length() > LONGITUD_MAXIMA) {
            throw new ExpresionNoValida("La expresión supera " + LONGITUD_MAXIMA + " caracteres", -1);
        }
        return new Compilada(texto, Sintactico.analizar(texto, Map.copyOf(campos)));
    }

    /** Una expresión compilada, con su texto para los mensajes. */
    private record Compilada(String texto, Nodo raiz) implements Expresion {

        @Override
        public TipoValor tipo() {
            return raiz.tipo();
        }

        @Override
        public Valor evaluar(Contexto contexto) {
            return raiz.evaluar(contexto);
        }

        @Override
        public String toString() {
            return texto;
        }
    }
}
