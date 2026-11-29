package com.veris.conciliacion.core;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Existe para que la medición de cobertura del núcleo siempre tenga datos (DEC-033; TSK-007, AP-171).
 *
 * <p>Sin ninguna prueba en el módulo, JaCoCo no genera datos y se salta la comprobación del 90 % sin
 * fallar: una clase de cálculo sin pruebas pasaría. Con esta prueba, esa clase da 0 % y la construcción
 * falla. No se borra aunque el núcleo tenga ya otras pruebas: el umbral no puede depender de que existan.
 */
@DisplayName("Cobertura del núcleo (DEC-033)")
class CoberturaDelNucleoTest {

    @Test
    @DisplayName("La medición de cobertura del núcleo siempre tiene datos que comprobar")
    void laMedicionSiempreTieneDatos() {
        assertThat(CoberturaDelNucleoTest.class.getPackageName()).isEqualTo("com.veris.conciliacion.core");
    }
}
