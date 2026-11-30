package com.veris.conciliacion.core.canonical;

import com.veris.conciliacion.core.expresiones.TipoValor;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import tools.jackson.databind.JsonNode;

/**
 * Los nombres canónicos de {@code config/common/campos-canonicos.yaml}, la fuente única de nombres (DEC-011 p. 3).
 * El núcleo no tiene la lista escrita: la recibe del pack común.
 *
 * @param tipos el tipo de cada campo canónico, por nombre
 * @param columnasFisicas la columna del modelo de los campos cuyo nombre difiere ({@code columna_fisica})
 * @param valores los valores admitidos de los campos {@code enum}
 */
public record CamposCanonicos(
        Map<String, String> tipos, Map<String, String> columnasFisicas, Map<String, List<String>> valores) {

    /** Valor de {@code destino} en un layout para una columna que solo se guarda en el registro original. */
    public static final String IGNORAR = "ignorar";

    public CamposCanonicos {
        tipos = Map.copyOf(tipos);
        columnasFisicas = Map.copyOf(columnasFisicas);
        valores = Map.copyOf(valores);
    }

    /** Los campos del árbol de {@code campos-canonicos.yaml}, ya validado contra su esquema. */
    public static CamposCanonicos desde(JsonNode camposCanonicos) {
        Map<String, String> tipos = new TreeMap<>();
        Map<String, String> columnas = new TreeMap<>();
        Map<String, List<String>> valores = new TreeMap<>();
        for (Map.Entry<String, JsonNode> campo : camposCanonicos.path("campos").properties()) {
            JsonNode definicion = campo.getValue();
            tipos.put(campo.getKey(), texto(definicion.path("tipo")).orElse(""));
            texto(definicion.path("columna_fisica")).ifPresent(columna -> columnas.put(campo.getKey(), columna));
            if (definicion.path("valores").isArray()) {
                List<String> admitidos = new ArrayList<>();
                definicion.path("valores").forEach(valor -> texto(valor).ifPresent(admitidos::add));
                valores.put(campo.getKey(), List.copyOf(admitidos));
            }
        }
        return new CamposCanonicos(tipos, columnas, valores);
    }

    public boolean existe(String nombre) {
        return tipos.containsKey(nombre);
    }

    /** La columna del modelo donde se guarda el campo: la suya propia si no declara otra. */
    public String columnaFisica(String nombre) {
        return columnasFisicas.getOrDefault(nombre, nombre);
    }

    /** El tipo de cada campo para el evaluador de expresiones (DEC-009): con él se comprueban al compilar. */
    public Map<String, TipoValor> tiposDeExpresion() {
        Map<String, TipoValor> deExpresion = new HashMap<>();
        tipos.forEach((nombre, tipo) -> deExpresion.put(nombre, TipoValor.deCampoCanonico(tipo)));
        return Map.copyOf(deExpresion);
    }

    /** Si un valor es uno de los admitidos por un campo {@code enum}. */
    public boolean admite(String campo, String valor) {
        return valores.getOrDefault(campo, List.of()).contains(valor);
    }

    private static Optional<String> texto(JsonNode nodo) {
        return nodo.isString() ? Optional.of(nodo.stringValue()) : Optional.empty();
    }
}
