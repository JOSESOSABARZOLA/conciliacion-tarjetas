package com.veris.conciliacion.core.pack;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RecorridoTest {

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource(
            delimiter = '|',
            value = {
                "$|''",
                "$.banco.id|/banco/id",
                "$.calculos.impuestos.iva[0].tasa|/calculos/impuestos/iva/0/tasa",
                "$['clave con espacio'].x|/clave con espacio/x",
                "sin dólar|sin dólar"
            })
    void ubicacionDelValidadorComoJsonPointer(String ubicacion, String esperado) {
        assertThat(Recorrido.comoJsonPointer(ubicacion)).isEqualTo(esperado);
    }
}
