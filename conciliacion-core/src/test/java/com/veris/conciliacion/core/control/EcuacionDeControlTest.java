package com.veris.conciliacion.core.control;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.veris.conciliacion.core.canonical.Money;
import java.util.EnumMap;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La ecuación de control, exacta al centavo (HU-024; RB-4, RB-29, DIN-22, DIN-23; DEC-007). La forma ampliada es
 * provisional (D-6): cada término se guarda por separado.
 */
@DisplayName("Ecuación de control (HU-024; DEC-007)")
class EcuacionDeControlTest {

    private static Recuento recuento(long conteo, String monto) {
        return new Recuento(conteo, Money.de(monto));
    }

    private static Map<TerminoDeControl, Recuento> terminos(Recuento conciliadas, Recuento errores) {
        Map<TerminoDeControl, Recuento> terminos = new EnumMap<>(TerminoDeControl.class);
        terminos.put(TerminoDeControl.CONCILIADAS, conciliadas);
        terminos.put(TerminoDeControl.ERRORES_ABIERTOS, errores);
        return terminos;
    }

    @Test
    @DisplayName("CP-024-01-1 Lo procesado más los errores igual al total del banco cuadra, al centavo")
    void cuadraAlCentavo() {
        ResultadoDeControl resultado = EcuacionDeControl.calcular(
                terminos(recuento(1_520, "746160.00"), recuento(9, "2757.92")),
                Recuento.CERO,
                recuento(1_529, "748917.92"));

        assertThat(resultado.cuadraMonto()).isTrue();
        assertThat(resultado.cuadraConteo()).isTrue();
        assertThat(resultado.cuadra()).isTrue();
        assertThat(resultado.procesado()).isEqualTo(recuento(1_529, "748917.92"));
        assertThat(resultado.diferencia()).isEqualTo(Recuento.CERO);
    }

    @Test
    @DisplayName("DIN-23 Las cifras documentadas no cuadran: 748.917,92 − 746.160,00 es 2.757,92, no 2.757,32")
    void ejemploDocumentadoNoCuadra() {
        ResultadoDeControl resultado = EcuacionDeControl.calcular(
                terminos(recuento(1_520, "746160.00"), recuento(9, "2757.32")),
                Recuento.CERO,
                recuento(1_529, "748917.92"));

        assertThat(resultado.cuadra())
                .as("hallazgo: el ejemplo de CA-024-01 y DIN-23 tiene una diferencia de 0,60")
                .isFalse();
        assertThat(resultado.diferencia()).isEqualTo(recuento(0, "0.60"));
    }

    @Test
    @DisplayName("CP-024-02-1 Una conciliación que no cuadra por 0,01 queda sin cuadrar, con la diferencia exacta")
    void unCentavo() {
        ResultadoDeControl resultado = EcuacionDeControl.calcular(
                terminos(recuento(1_520, "746160.00"), recuento(9, "2757.91")),
                Recuento.CERO,
                recuento(1_529, "748917.92"));

        assertThat(resultado.cuadraMonto()).isFalse();
        assertThat(resultado.cuadraConteo()).isTrue();
        assertThat(resultado.cuadra()).isFalse();
        assertThat(resultado.diferencia()).isEqualTo(recuento(0, "0.01"));
    }

    @Test
    @DisplayName("HU-024 Un registro de más o de menos no cuadra en conteo, aunque el monto coincida")
    void unRegistroDeMas() {
        ResultadoDeControl resultado = EcuacionDeControl.calcular(
                terminos(recuento(3, "30.00"), recuento(1, "0.00")), Recuento.CERO, recuento(3, "30.00"));

        assertThat(resultado.cuadraConteo()).isFalse();
        assertThat(resultado.cuadraMonto()).isTrue();
        assertThat(resultado.diferencia()).isEqualTo(recuento(-1, "0.00"));
    }

    @Test
    @DisplayName("D-6 Todos los términos suman; las excluidas se guardan aparte y no suman (DIN-10)")
    void todosLosTerminos() {
        Map<TerminoDeControl, Recuento> terminos = new EnumMap<>(TerminoDeControl.class);
        terminos.put(TerminoDeControl.CONCILIADAS, recuento(10, "100.00"));
        terminos.put(TerminoDeControl.PENDIENTES_LEGITIMAS, recuento(1, "1.00"));
        terminos.put(TerminoDeControl.PROPUESTAS_DEBILES, recuento(2, "2.00"));
        terminos.put(TerminoDeControl.ERRORES_ABIERTOS, recuento(3, "3.00"));
        terminos.put(TerminoDeControl.RECHAZADAS, recuento(4, "4.00"));
        terminos.put(TerminoDeControl.SOBRANTES, recuento(5, "5.00"));

        ResultadoDeControl resultado =
                EcuacionDeControl.calcular(terminos, recuento(7, "0.00"), recuento(25, "115.00"));

        assertThat(resultado.cuadra()).isTrue();
        assertThat(resultado.excluidas()).isEqualTo(recuento(7, "0.00"));
        assertThat(resultado.termino(TerminoDeControl.SOBRANTES)).isEqualTo(recuento(5, "5.00"));
    }

    @Test
    @DisplayName("D-6 Un término sin registros cuenta como cero, y aparece en el resultado")
    void terminoAusente() {
        ResultadoDeControl resultado = EcuacionDeControl.calcular(
                terminos(recuento(2, "20.00"), Recuento.CERO), Recuento.CERO, recuento(2, "20.00"));

        assertThat(resultado.terminos()).containsOnlyKeys(TerminoDeControl.values());
        assertThat(resultado.termino(TerminoDeControl.SOBRANTES)).isEqualTo(Recuento.CERO);
        assertThat(TerminoDeControl.ERRORES_ABIERTOS.clave()).isEqualTo("errores_abiertos");
    }

    @Test
    @DisplayName("CP-024-01-11 Los vales que esperan al banco suman en la ecuación con su propio término (AP-293)")
    void esperandoAlBanco() {
        Map<TerminoDeControl, Recuento> terminos = new EnumMap<>(TerminoDeControl.class);
        terminos.put(TerminoDeControl.CONCILIADAS, recuento(6, "60.00"));
        terminos.put(TerminoDeControl.RECHAZADAS, recuento(1, "4.00"));
        terminos.put(TerminoDeControl.ESPERANDO_BANCO, recuento(3, "30.00"));

        ResultadoDeControl resultado = EcuacionDeControl.calcular(terminos, Recuento.CERO, recuento(10, "94.00"));

        assertThat(resultado.cuadra()).isTrue();
        assertThat(resultado.termino(TerminoDeControl.ESPERANDO_BANCO)).isEqualTo(recuento(3, "30.00"));
        assertThat(TerminoDeControl.ESPERANDO_BANCO.clave()).isEqualTo("esperando_banco");
    }

    @Test
    @DisplayName("RNF-040 Un recuento suma exacto al centavo y no admite un importe vacío")
    void recuentoValido() {
        assertThatThrownBy(() -> new Recuento(1, null)).isInstanceOf(NullPointerException.class);
        assertThat(recuento(1, "0.10").mas(recuento(2, "0.20"))).isEqualTo(recuento(3, "0.30"));
    }
}
