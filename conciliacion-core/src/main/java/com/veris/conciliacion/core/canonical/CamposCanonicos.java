package com.veris.conciliacion.core.canonical;

import java.util.Map;
import java.util.TreeMap;
import tools.jackson.databind.JsonNode;

/**
 * Los nombres canónicos de {@code config/common/campos-canonicos.yaml}, la fuente única de nombres (DEC-011 p. 3).
 * El núcleo no tiene la lista escrita: la recibe del pack común.
 *
 * @param tipos el tipo de cada campo canónico, por nombre
 */
public record CamposCanonicos(Map<String, String> tipos) {

    /** Valor de {@code destino} en un layout para una columna que solo se guarda en el registro original. */
    public static final String IGNORAR = "ignorar";

    public CamposCanonicos {
        tipos = Map.copyOf(tipos);
    }

    /** Los campos del árbol de {@code campos-canonicos.yaml}, ya validado contra su esquema. */
    public static CamposCanonicos desde(JsonNode camposCanonicos) {
        Map<String, String> tipos = new TreeMap<>();
        for (Map.Entry<String, JsonNode> campo : camposCanonicos.path("campos").properties()) {
            JsonNode tipo = campo.getValue().path("tipo");
            tipos.put(campo.getKey(), tipo.isString() ? tipo.stringValue() : "");
        }
        return new CamposCanonicos(tipos);
    }

    public boolean existe(String nombre) {
        return tipos.containsKey(nombre);
    }
}
