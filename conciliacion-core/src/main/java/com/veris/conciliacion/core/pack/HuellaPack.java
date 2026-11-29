package com.veris.conciliacion.core.pack;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * La serialización canónica del pack y su huella (DOC-013 §3.1.6): JSON con las claves ordenadas y sin
 * comentarios, de modo que el orden de las claves, el formato o los comentarios del YAML no cambian la huella.
 */
final class HuellaPack {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private HuellaPack() {}

    static String configCanonica(PackLeido pack) {
        ObjectNode raiz = JSON.createObjectNode();
        raiz.put("ambito", pack.contenido().ambito().name());
        ObjectNode archivos = raiz.putObject("archivos");
        new TreeMap<>(pack.arboles()).forEach((ruta, arbol) -> archivos.set(ruta, ordenado(arbol)));
        return JSON.writeValueAsString(raiz);
    }

    /** SHA-256 del texto en UTF-8, en hexadecimal en minúsculas (PMD-10). */
    static String sha256(String texto) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(texto.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("La JVM no tiene SHA-256", e);
        }
    }

    private static JsonNode ordenado(JsonNode nodo) {
        if (nodo.isObject()) {
            Map<String, JsonNode> propiedades = new TreeMap<>();
            for (Map.Entry<String, JsonNode> propiedad : nodo.properties()) {
                propiedades.put(propiedad.getKey(), propiedad.getValue());
            }
            ObjectNode copia = JSON.createObjectNode();
            propiedades.forEach((nombre, valor) -> copia.set(nombre, ordenado(valor)));
            return copia;
        }
        if (nodo.isArray()) {
            ArrayNode copia = JSON.createArrayNode();
            for (int i = 0; i < nodo.size(); i++) {
                copia.add(ordenado(nodo.get(i)));
            }
            return copia;
        }
        return nodo;
    }
}
