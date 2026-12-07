package com.veris.conciliacion.batch.aplicacion.exportacion;

import static org.assertj.core.api.Assertions.assertThat;

import com.veris.conciliacion.core.calculation.CatalogoDeCausales;
import com.veris.conciliacion.core.calculation.CatalogoDeCausales.Causal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Reporte para el liquidador: la descripción de la causal de cada vale rechazado (CA-035-02; AP-280)")
class ReporteBancoCausalesTest {

    private static final Optional<CatalogoDeCausales> CATALOGO = Optional.of(CatalogoDeCausales.de(
            List.of(new Causal("18", ".", "."), new Causal("28", "Autorizacion negada", "AUTORIZA.NEGADA"))));

    @Test
    @DisplayName("CP-035-02-13 La descripción sale del catálogo, o dice por qué no la hay (D1 y D3)")
    void descripcion() {
        assertThat(ReporteBancoService.descripcionDeLaCausal("28", CATALOGO)).isEqualTo("Autorizacion negada");
        assertThat(ReporteBancoService.descripcionDeLaCausal("18", CATALOGO))
                .isEqualTo("Sin descripción en el catálogo");
        assertThat(ReporteBancoService.descripcionDeLaCausal("26", CATALOGO)).isEqualTo("Fuera del catálogo");
        assertThat(ReporteBancoService.descripcionDeLaCausal("26", Optional.empty()))
                .isEqualTo("Sin catálogo de causales");
        assertThat(ReporteBancoService.descripcionDeLaCausal(null, CATALOGO))
                .as("sin causal no hay nada que describir")
                .isEmpty();
    }
}
