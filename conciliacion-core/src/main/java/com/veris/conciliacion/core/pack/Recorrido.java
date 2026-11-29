package com.veris.conciliacion.core.pack;

import java.util.Map;
import java.util.function.BiConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;

/** Recorre un árbol y da la ubicación de cada valor como JSON Pointer (RFC 6901). */
final class Recorrido {

    private static final Pattern SEGMENTO = Pattern.compile("\\.([^.\\[\\]]+)|\\[(\\d+)]|\\['([^']*)']");

    private Recorrido() {}

    /** Visita cada valor de texto del árbol con su ubicación. */
    static void textos(JsonNode nodo, BiConsumer<String, String> visita) {
        textos(nodo, "", visita);
    }

    /** Visita cada nombre de propiedad del árbol con la ubicación del objeto que la contiene. */
    static void propiedades(JsonNode nodo, BiConsumer<String, String> visita) {
        propiedades(nodo, "", visita);
    }

    /** El texto del nodo, o nulo si no es de texto (Jackson 3 no convierte otros tipos). */
    static String texto(JsonNode nodo) {
        return nodo.isString() ? nodo.stringValue() : null;
    }

    /** Añade un segmento a una ubicación, escapando {@code ~} y {@code /}. */
    static String hijo(String ruta, String segmento) {
        return ruta + "/" + segmento.replace("~", "~0").replace("/", "~1");
    }

    /**
     * Convierte la ubicación que da el validador de esquemas ({@code $.a.b[0]} o {@code $['a b']}) en un JSON
     * Pointer. Lo que no reconoce lo devuelve como llegó.
     */
    static String comoJsonPointer(String ubicacion) {
        if (!ubicacion.startsWith("$")) {
            return ubicacion;
        }
        StringBuilder puntero = new StringBuilder();
        Matcher matcher = SEGMENTO.matcher(ubicacion.substring(1));
        int fin = 0;
        while (matcher.find() && matcher.start() == fin) {
            String segmento = matcher.group(1) != null
                    ? matcher.group(1)
                    : matcher.group(2) != null ? matcher.group(2) : matcher.group(3);
            puntero.append(hijo("", segmento));
            fin = matcher.end();
        }
        return fin == ubicacion.length() - 1 ? puntero.toString() : ubicacion;
    }

    private static void textos(JsonNode nodo, String ruta, BiConsumer<String, String> visita) {
        if (nodo.isString()) {
            visita.accept(ruta, nodo.stringValue());
        } else if (nodo.isArray()) {
            for (int i = 0; i < nodo.size(); i++) {
                textos(nodo.get(i), hijo(ruta, Integer.toString(i)), visita);
            }
        } else if (nodo.isObject()) {
            for (Map.Entry<String, JsonNode> propiedad : nodo.properties()) {
                textos(propiedad.getValue(), hijo(ruta, propiedad.getKey()), visita);
            }
        }
    }

    private static void propiedades(JsonNode nodo, String ruta, BiConsumer<String, String> visita) {
        if (nodo.isArray()) {
            for (int i = 0; i < nodo.size(); i++) {
                propiedades(nodo.get(i), hijo(ruta, Integer.toString(i)), visita);
            }
        } else if (nodo.isObject()) {
            for (Map.Entry<String, JsonNode> propiedad : nodo.properties()) {
                visita.accept(ruta, propiedad.getKey());
                propiedades(propiedad.getValue(), hijo(ruta, propiedad.getKey()), visita);
            }
        }
    }
}
