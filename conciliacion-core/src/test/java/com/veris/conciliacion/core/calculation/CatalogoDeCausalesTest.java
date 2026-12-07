package com.veris.conciliacion.core.calculation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.veris.conciliacion.core.calculation.CatalogoDeCausales.Causal;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("El catálogo de causales de rechazo del liquidador (HU-035; AP-280)")
class CatalogoDeCausalesTest {

    @Test
    @DisplayName("CP-035-02-4 El código se compara sin espacios ni ceros a la izquierda, como lo da la celda numérica")
    void normalizar() {
        assertThat(CatalogoDeCausales.normalizar(" 28 ")).isEqualTo("28");
        assertThat(CatalogoDeCausales.normalizar("028")).isEqualTo("28");
        assertThat(CatalogoDeCausales.normalizar("0")).isEqualTo("0");
        assertThat(CatalogoDeCausales.normalizar("000")).isEqualTo("0");
        assertThat(CatalogoDeCausales.normalizar("A01"))
                .as("un código que no es número queda igual")
                .isEqualTo("A01");
    }

    @Test
    @DisplayName("CP-035-02-5 Busca la causal de un vale y conserva el orden y los textos del catálogo")
    void buscar() {
        CatalogoDeCausales catalogo = CatalogoDeCausales.de(List.of(
                new Causal("28", "Autorizacion negada", "AUTORIZA.NEGADA"),
                new Causal("01", "PRODUCTO ESPECIAL", null)));

        assertThat(catalogo.buscar("28")).map(Causal::descripcion).contains("Autorizacion negada");
        assertThat(catalogo.buscar("1"))
                .as("el código del catálogo también se normaliza")
                .map(Causal::codigo)
                .contains("1");
        assertThat(catalogo.buscar("26")).isEmpty();
        assertThat(catalogo.buscar(null)).isEmpty();
        assertThat(catalogo.causales().keySet()).containsExactly("28", "1");
    }

    @Test
    @DisplayName("CP-035-02-6 Una descripción sin letras ni números no describe la causal (D3)")
    void tieneDescripcion() {
        assertThat(new Causal("18", ".", ".").tieneDescripcion()).isFalse();
        assertThat(new Causal("18", null, null).tieneDescripcion()).isFalse();
        assertThat(new Causal("2", "Vale Dif.<parametros", null).tieneDescripcion())
                .isTrue();
    }

    @Test
    @DisplayName("CP-035-02-7 Un código repetido no se admite: V1 lo impide en un pack habilitado")
    void repetido() {
        assertThatThrownBy(
                        () -> CatalogoDeCausales.de(List.of(new Causal("28", "A", null), new Causal("028", "B", null))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("28");
    }
}
