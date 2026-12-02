package com.veris.conciliacion.core.matching;

import static org.assertj.core.api.Assertions.assertThat;

import com.veris.conciliacion.core.canonical.Money;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.Colision;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.Conciliado;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.DiferenciaDeValor;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.SinRegistro;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Lo no cruzado, con su motivo del catálogo y sin datos del registro (HU-036). Valores inventados. */
@DisplayName("Errores del cruce (HU-036)")
class ErrorDelVoucherTest {

    private static final PartidaCandidata PARTIDA =
            new PartidaCandidata(10, "h10", LlaveDeCruce.de(List.of("777", "4521", "99881")), Money.de("25.51"));

    @Test
    @DisplayName("CP-036-01-2 Ningún vale no cruzado queda sin motivo; el conciliado no tiene error")
    void cadaResultadoConSuMotivo() {
        assertThat(ErrorDelVoucher.de(new Conciliado(1, PARTIDA))).isEmpty();
        assertThat(ErrorDelVoucher.de(new SinRegistro(2))).hasValueSatisfying(error -> {
            assertThat(error.motivo()).isEqualTo(MotivoDeError.SIN_REGISTRO);
            assertThat(error.candidatos()).isEmpty();
        });
        assertThat(ErrorDelVoucher.de(new Colision(3, List.of(PARTIDA)))).hasValueSatisfying(error -> {
            assertThat(error.motivo()).isEqualTo(MotivoDeError.COLISION);
            assertThat(error.candidatos()).containsExactly(PARTIDA);
        });
        assertThat(ErrorDelVoucher.de(new DiferenciaDeValor(4, PARTIDA, Money.de("-0.01"))))
                .hasValueSatisfying(error -> {
                    assertThat(error.motivo()).isEqualTo(MotivoDeError.DIF_VALOR_CENTAVOS);
                    assertThat(error.detalle())
                            .startsWith("El vale vale 0.01 menos que la cuenta por cobrar con sus llaves")
                            .contains("liquidador − ERP: -0.01");
                    assertThat(error.candidatos()).containsExactly(PARTIDA);
                });
        assertThat(ErrorDelVoucher.de(new DiferenciaDeValor(6, PARTIDA, Money.de("5.00"))))
                .hasValueSatisfying(error -> assertThat(error.detalle())
                        .startsWith("El vale vale 5.00 más que la cuenta por cobrar con sus llaves")
                        .contains("liquidador − ERP: 5.00"));
    }

    @Test
    @DisplayName("DEC-008 §2.4 Un vale rechazado por el liquidador queda con su motivo, sin candidatos")
    void rechazo() {
        ErrorDelVoucher error = ErrorDelVoucher.rechazo(5);

        assertThat(error.voucherId()).isEqualTo(5);
        assertThat(error.motivo()).isEqualTo(MotivoDeError.RECHAZO_BANCO);
        assertThat(error.candidatos()).isEmpty();
    }

    @Test
    @DisplayName("HU-036 El detalle no lleva las llaves ni datos del registro, solo cifras")
    void detalleSinDatosDelRegistro() {
        assertThat(ErrorDelVoucher.de(new Colision(3, List.of(PARTIDA)))
                        .orElseThrow()
                        .detalle())
                .doesNotContain("777", "4521", "99881");
    }
}
