package com.veris.conciliacion.batch.aplicacion.ingesta;

import com.veris.conciliacion.core.expresiones.Valor;
import java.util.LinkedHashMap;
import java.util.Map;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Cómo pasa un registro normalizado a las columnas del modelo. Lo comparten los dueños que escriben lo leído de un
 * archivo: los vouchers de una liquidación y las partidas del reporte de BC (DEC-057).
 */
public final class ColumnasNormalizadas {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String NULO = Character.toString('\u0000');

    private ColumnasNormalizadas() {}

    /** El valor de un campo canónico como valor de columna; vacío si el campo vino vacío. */
    public static Object comoColumna(Valor valor) {
        return switch (valor) {
            case Valor.Texto texto -> texto.valor();
            case Valor.Numero numero -> numero.valor();
            case Valor.Fecha fecha -> fecha.valor();
            case Valor.Booleano booleano -> Boolean.toString(booleano.valor());
            case Valor.Lista lista -> lista.toString();
            case Valor.Nulo nulo -> null;
        };
    }

    /** JSON para una columna JSONB, que no admite el carácter nulo (HMD-18); vacío si no hay nada que guardar. */
    public static String json(Map<String, String> valores) {
        if (valores.isEmpty()) {
            return null;
        }
        Map<String, String> limpios = new LinkedHashMap<>();
        valores.forEach((clave, valor) -> limpios.put(clave, valor.replace(NULO, "")));
        return JSON.writeValueAsString(limpios);
    }

    /**
     * Un objeto JSON guardado por {@link #json(Map)} u otro de textos (el registro original, los valores originales, el
     * contexto de la auditoría), en el orden en que viene; un valor nulo queda nulo y uno que no es texto, como JSON.
     * Vacío si no hay JSON.
     */
    public static Map<String, String> textos(String json) {
        Map<String, String> valores = new LinkedHashMap<>();
        if (json == null) {
            return valores;
        }
        for (Map.Entry<String, JsonNode> campo : JSON.readTree(json).properties()) {
            JsonNode valor = campo.getValue();
            valores.put(
                    campo.getKey(), valor.isNull() ? null : valor.isString() ? valor.stringValue() : valor.toString());
        }
        return valores;
    }
}
