package com.veris.conciliacion.core.calculation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.veris.conciliacion.core.canonical.Money;
import com.veris.conciliacion.core.expresiones.EvaluacionFallida;
import com.veris.conciliacion.core.expresiones.EvaluadorPropio;
import com.veris.conciliacion.core.expresiones.TipoValor;
import com.veris.conciliacion.core.expresiones.Valor;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Los cálculos de un vale cuando el liquidador los trae en su archivo (DOC-013 §3.3.2; AP-191, decisión 5), la
 * verificación de sus fórmulas (DIN-14) y la regla de rechazo del pack (DEC-008 §2.4). Valores inventados.
 */
@DisplayName("Cálculos del vale (HU-024; DIN-14, DIN-16)")
class CalculosDelVoucherTest {

    private static final Map<String, TipoValor> TIPOS = Map.of(
            "valor_total", TipoValor.NUMERO,
            "comision", TipoValor.NUMERO,
            "valor_pago", TipoValor.NUMERO,
            "iva", TipoValor.NUMERO,
            "retencion_renta", TipoValor.NUMERO,
            "estado_vale", TipoValor.TEXTO);

    private static Map<String, Valor> vale(String total, String comision, String pago) {
        Map<String, Valor> campos = new HashMap<>();
        campos.put("valor_total", Valor.numero(new BigDecimal(total)));
        campos.put("comision", Valor.numero(new BigDecimal(comision)));
        campos.put("valor_pago", Valor.numero(new BigDecimal(pago)));
        return campos;
    }

    @Test
    @DisplayName("AP-191 La comisión, el IVA y la renta del archivo quedan como cálculos del vale, sobre su total")
    void delArchivo() {
        Map<String, Valor> campos = vale("100.00", "4.50", "95.50");
        campos.put("iva", Valor.numero(new BigDecimal("0.54")));
        campos.put("retencion_renta", Valor.Nulo.VALOR);

        List<CalculoDelVoucher> calculos = CalculosDelArchivo.de(campos, Money.de("100.00"));

        assertThat(calculos)
                .containsExactly(
                        new CalculoDelVoucher(ConceptoDeCalculo.COMISION, Money.de("100.00"), Money.de("4.50")),
                        new CalculoDelVoucher(ConceptoDeCalculo.IVA, Money.de("100.00"), Money.de("0.54")));
        assertThat(ConceptoDeCalculo.RENTA.campo()).isEqualTo("retencion_renta");
    }

    @Test
    @DisplayName("CP-040-01-1 DIN-14: el total del vale es la comisión más el valor a pagar, al centavo")
    void formulaQueSeCumple() {
        VerificacionDeFormulas verificacion = new VerificacionDeFormulas(
                new EvaluadorPropio(),
                List.of(new Formula("total-vale", "valor_total == comision + valor_pago")),
                TIPOS);

        assertThat(verificacion.incumplidas(vale("100.00", "4.50", "95.50"))).isEmpty();
        assertThat(verificacion.incumplidas(vale("100.00", "4.50", "95.49"))).containsExactly("total-vale");
    }

    @Test
    @DisplayName("DIN-14 Una fórmula que no se puede evaluar en un vale cuenta como incumplida")
    void formulaSinValores() {
        VerificacionDeFormulas verificacion = new VerificacionDeFormulas(
                new EvaluadorPropio(),
                List.of(new Formula("total-vale", "valor_total == comision + valor_pago")),
                TIPOS);
        Map<String, Valor> sinComision = vale("100.00", "4.50", "95.50");
        sinComision.put("comision", Valor.Nulo.VALOR);

        assertThat(verificacion.incumplidas(sinComision)).containsExactly("total-vale");
    }

    @Test
    @DisplayName("DEC-008 §2.4 El pack dice qué vale es un rechazo; sin condición, ninguno lo es")
    void reglaDeRechazo() {
        ReglaDeRechazo regla = ReglaDeRechazo.de(new EvaluadorPropio(), "estado_vale == '2'", TIPOS);
        Map<String, Valor> rechazado = Map.of("estado_vale", Valor.texto("2"));
        Map<String, Valor> procesado = Map.of("estado_vale", Valor.texto("1"));

        assertThat(regla.esRechazo(rechazado)).isTrue();
        assertThat(regla.esRechazo(procesado)).isFalse();
        assertThat(regla.esRechazo(Map.of()))
                .as("sin el campo, la condición no se cumple")
                .isFalse();
        assertThat(ReglaDeRechazo.NINGUNO.esRechazo(rechazado)).isFalse();
    }

    @Test
    @DisplayName("V10 Una condición de rechazo que no compila no se acepta")
    void reglaQueNoCompila() {
        assertThatThrownBy(() -> ReglaDeRechazo.de(new EvaluadorPropio(), "estado_vale ==", TIPOS))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("rechazo");
    }

    @Test
    @DisplayName("V10 Una fórmula que no compila no se acepta")
    void formulaQueNoCompila() {
        assertThatThrownBy(() -> new VerificacionDeFormulas(
                        new EvaluadorPropio(), List.of(new Formula("rota", "valor_total ==")), TIPOS))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("rota");
    }

    @Test
    @DisplayName("AP-191 Las reglas del vale solo leen sus campos: ni parámetros ni calendario")
    void contextoDelVoucher() {
        ContextoDelVoucher contexto = new ContextoDelVoucher(Map.of());

        assertThat(contexto.campo("comision")).isEqualTo(Valor.Nulo.VALOR);
        assertThatThrownBy(() -> contexto.parametro("tasa")).isInstanceOf(EvaluacionFallida.class);
        assertThatThrownBy(() -> contexto.esDiaHabil(LocalDate.of(2026, 11, 24)))
                .isInstanceOf(EvaluacionFallida.class);
    }
}
