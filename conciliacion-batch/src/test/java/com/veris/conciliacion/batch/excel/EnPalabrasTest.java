package com.veris.conciliacion.batch.excel;

import static org.assertj.core.api.Assertions.assertThat;

import com.veris.conciliacion.batch.aplicacion.corrida.TipoDeCorrida;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Los códigos internos en palabras, en los reportes del corte (AP-396)")
class EnPalabrasTest {

    @Test
    @DisplayName("AP-396 Todos los estados del vale y los tipos de corrida tienen sus palabras; un código desconocido"
            + " se ve tal cual")
    void todosLosCodigos() {
        assertThat(VoucherQueryService.ESTADOS)
                .allSatisfy(
                        estado -> assertThat(EnPalabras.estadoDelVale(estado)).isNotEqualTo(estado));
        assertThat(TipoDeCorrida.values())
                .allSatisfy(tipo ->
                        assertThat(EnPalabras.tipoDeCorrida(tipo.name())).isNotEqualTo(tipo.name()));
        assertThat(EnPalabras.estadoDelVale("NUEVO")).isEqualTo("NUEVO");
    }
}
