package com.veris.conciliacion.core.pack;

import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * Lee un YAML de un pack a un árbol. Rechaza las claves repetidas y lee todo número con decimales como
 * {@code BigDecimal}, nunca como coma flotante (R-09); los importes y las tasas van además como texto (esquemas).
 */
final class LectorYaml {

    /** Un pack es configuración escrita a mano: un archivo más grande que esto no es un pack. */
    static final int TAMANO_MAXIMO_CARACTERES = 1_048_576;

    private static final YAMLMapper YAML = YAMLMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .build();

    private LectorYaml() {}

    /**
     * El árbol del texto.
     *
     * @throws YamlNoValido si el texto es demasiado grande, está vacío o no es YAML válido
     */
    static JsonNode leer(String texto) {
        if (texto.length() > TAMANO_MAXIMO_CARACTERES) {
            throw new YamlNoValido("supera " + TAMANO_MAXIMO_CARACTERES + " caracteres");
        }
        JsonNode arbol;
        try {
            arbol = YAML.readTree(texto);
        } catch (RuntimeException e) {
            throw new YamlNoValido(e.getMessage());
        }
        if (arbol == null || arbol.isMissingNode() || arbol.isNull()) {
            throw new YamlNoValido("está vacío");
        }
        return arbol;
    }

    /** El texto de un pack no se puede leer como YAML. */
    static final class YamlNoValido extends RuntimeException {

        private static final long serialVersionUID = 1L;

        YamlNoValido(String motivo) {
            super(motivo);
        }
    }
}
