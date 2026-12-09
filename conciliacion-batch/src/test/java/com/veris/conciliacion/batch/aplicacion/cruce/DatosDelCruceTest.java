package com.veris.conciliacion.batch.aplicacion.cruce;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Datos con que se comparan un vale y su cuenta por cobrar (SCR-007; AP-306)")
class DatosDelCruceTest {

    private static final DatosDelCruce VALE =
            new DatosDelCruce("0001", "0042", "AAA111", LocalDate.of(2026, 12, 1), new BigDecimal("10.00"));

    @Test
    @DisplayName(
            "CP-051-01-14 Lo que no coincide va en el orden lote, voucher, autorización, fecha y valor; el valor se"
                    + " compara por importe, no por escala")
    void loQueNoCoincide() {
        assertThat(VALE.noCoincidenCon(
                        new DatosDelCruce("0001", "0042", "AAA111", LocalDate.of(2026, 12, 1), new BigDecimal("10.0"))))
                .isEmpty();
        assertThat(VALE.noCoincidenCon(new DatosDelCruce(
                        "0002", "0043", "BBB222", LocalDate.of(2026, 12, 2), new BigDecimal("10.01"))))
                .containsExactly("lote", "voucher", "autorizacion", "fecha", "valor");
        assertThat(VALE.noCoincidenCon(
                        new DatosDelCruce("0001", "0042", null, LocalDate.of(2026, 12, 1), new BigDecimal("10.00"))))
                .as("una autorización que falta en un lado no coincide")
                .containsExactly("autorizacion");
    }

    @Test
    @DisplayName("CP-051-01-14 Las llaves de un nivel del pack van con el nombre de su dato, en su orden; una sin dato"
            + " conserva su nombre")
    void llavesConElNombreDeSuDato() {
        assertThat(DatosDelCruce.datosDeLasLlaves(List.of("lote", "voucher", "valor_total", "fecha_vale")))
                .containsExactly("lote", "voucher", "valor", "fecha");
        assertThat(DatosDelCruce.datosDeLasLlaves(List.of("autorizacion", "referencia")))
                .containsExactly("autorizacion", "referencia");
    }
}
