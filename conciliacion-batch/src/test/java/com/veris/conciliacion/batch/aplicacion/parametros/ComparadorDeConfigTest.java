package com.veris.conciliacion.batch.aplicacion.parametros;

import static org.assertj.core.api.Assertions.assertThat;

import com.veris.conciliacion.batch.aplicacion.parametros.ComparadorDeConfig.Cambio;
import java.util.List;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@DisplayName("Comparación de dos versiones de reglas (SCR-018; AP-231)")
class ComparadorDeConfigTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Test
    @DisplayName("CP-060-01-1 Dos versiones iguales no tienen diferencias")
    void iguales() {
        JsonNode config = json("{\"bank.yaml\": {\"pack_version\": \"1.0.0\", \"calendario\": [1, 2]}}");
        assertThat(ComparadorDeConfig.comparar(config, config)).isEmpty();
    }

    @Test
    @DisplayName("CP-060-01-2 Cada cambio lleva su archivo, su ruta como puntero JSON y el valor de antes y de después")
    void cambios() {
        JsonNode antes = json("{\"bank.yaml\": {\"pack_version\": \"1.0.0\", \"a/b\": 1, \"quitada\": true,"
                + " \"lista\": [1, 2, 3]}, \"layouts/viejo.yaml\": {\"x\": 1}}");
        JsonNode despues = json("{\"bank.yaml\": {\"pack_version\": \"1.1.0\", \"a/b\": 1, \"nueva\": \"si\","
                + " \"lista\": [1, 5]}, \"layouts/nuevo.yaml\": {\"y\": 2}}");

        List<Cambio> cambios = ComparadorDeConfig.comparar(antes, despues);

        assertThat(cambios)
                .extracting(Cambio::archivo, Cambio::ruta, Cambio::cambio)
                .containsExactly(
                        Tuple.tuple("bank.yaml", "/lista/1", "CAMBIADO"),
                        Tuple.tuple("bank.yaml", "/lista/2", "QUITADO"),
                        Tuple.tuple("bank.yaml", "/nueva", "AGREGADO"),
                        Tuple.tuple("bank.yaml", "/pack_version", "CAMBIADO"),
                        Tuple.tuple("bank.yaml", "/quitada", "QUITADO"),
                        Tuple.tuple("layouts/nuevo.yaml", "", "AGREGADO"),
                        Tuple.tuple("layouts/viejo.yaml", "", "QUITADO"));
        Cambio version = cambios.get(3);
        assertThat(version.antes().asString()).isEqualTo("1.0.0");
        assertThat(version.despues().asString()).isEqualTo("1.1.0");
        assertThat(cambios.get(5).antes()).isNull();
    }

    @Test
    @DisplayName("CP-060-01-3 Una clave con barra o tilde se escapa en la ruta según RFC 6901")
    void escapa() {
        JsonNode antes = json("{\"f.yaml\": {\"a/b\": 1, \"c~d\": 1}}");
        JsonNode despues = json("{\"f.yaml\": {\"a/b\": 2, \"c~d\": 2}}");
        assertThat(ComparadorDeConfig.comparar(antes, despues))
                .extracting(Cambio::ruta)
                .containsExactly("/a~1b", "/c~0d");
    }

    private static JsonNode json(String texto) {
        return JSON.readTree(texto);
    }
}
