package com.veris.conciliacion.core.exporterp;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Texto contable del sobrante con la plantilla del pack (RB-23)")
class TextoDeSobranteTest {

    private static final String PLANTILLA =
            "SOBRANTE {numero_liquidacion} {lote} {referencia} {fecha_vale} {autorizacion}";

    @Test
    @DisplayName("CP-046-01-1 Cada campo de la plantilla toma el valor del vale, y uno que no trae queda fuera")
    void sustituye() {
        Map<String, String> valores = new HashMap<>(Map.of(
                "numero_liquidacion", "12387170",
                "lote", "0007",
                "fecha_vale", "2026-11-25",
                "autorizacion", "A1B2C3"));
        valores.put("referencia", null);

        assertThat(TextoDeSobrante.de(PLANTILLA, valores)).isEqualTo("SOBRANTE 12387170 0007 2026-11-25 A1B2C3");
    }

    @Test
    @DisplayName("CP-046-01-2 Un valor con caracteres especiales se escribe tal cual")
    void sinInterpretar() {
        assertThat(TextoDeSobrante.de("S {lote}", Map.of("lote", "$1\\2"))).isEqualTo("S $1\\2");
    }
}
