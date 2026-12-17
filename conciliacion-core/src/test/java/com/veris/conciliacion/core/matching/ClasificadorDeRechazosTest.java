package com.veris.conciliacion.core.matching;

import static com.veris.conciliacion.core.matching.CausaDeRechazo.AMBIGUO;
import static com.veris.conciliacion.core.matching.CausaDeRechazo.COBRO_DIVIDIDO;
import static com.veris.conciliacion.core.matching.CausaDeRechazo.FORMULA_INCUMPLIDA;
import static com.veris.conciliacion.core.matching.CausaDeRechazo.RECHAZO_LIQUIDADOR;
import static com.veris.conciliacion.core.matching.CausaDeRechazo.SIN_REGISTRO_AX;
import static com.veris.conciliacion.core.matching.CausaDeRechazo.SOLO_FECHA;
import static com.veris.conciliacion.core.matching.CausaDeRechazo.VALE_DISTINTO;
import static com.veris.conciliacion.core.matching.CausaDeRechazo.VALOR_DISTINTO;
import static org.assertj.core.api.Assertions.assertThat;

import com.veris.conciliacion.core.canonical.Money;
import com.veris.conciliacion.core.matching.ClasificadorDeRechazos.Clasificado;
import com.veris.conciliacion.core.matching.ClasificadorDeRechazos.CuentaSinConciliar;
import com.veris.conciliacion.core.matching.ClasificadorDeRechazos.ValeSinConciliar;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** La causa de cada vale sin conciliar, con un caso por regla y el orden entre ellas. Datos inventados. */
@DisplayName("Causa de los vales rechazados (AP-401)")
class ClasificadorDeRechazosTest {

    private static final LocalDate DIA = LocalDate.of(2026, 11, 10);

    private static ValeSinConciliar vale(long id, String lote, String voucher, String valor) {
        return new ValeSinConciliar(id, lote, voucher, Money.de(valor), DIA, Optional.empty());
    }

    private static CuentaSinConciliar cuenta(long id, String lote, String voucher, String valor, LocalDate fecha) {
        return new CuentaSinConciliar(id, lote, voucher, Money.de(valor), fecha);
    }

    private static CuentaSinConciliar cuenta(long id, String lote, String voucher, String valor) {
        return cuenta(id, lote, voucher, valor, DIA);
    }

    private static Clasificado clasificar(ValeSinConciliar vale, CuentaSinConciliar... cuentas) {
        return ClasificadorDeRechazos.clasificar(List.of(vale), List.of(cuentas))
                .getFirst();
    }

    private static List<Long> relacionadas(Clasificado clasificado) {
        return clasificado.relacionadas().stream().map(CuentaSinConciliar::id).toList();
    }

    @Test
    @DisplayName("AMBIGUO: dos cuentas por cobrar con el mismo lote, vale, valor y fecha")
    void ambiguoEnAx() {
        Clasificado clasificado = clasificar(
                vale(1, "10", "500", "20.00"),
                cuenta(7, "10", "500", "20.00"),
                cuenta(8, "10", "500", "20.00"),
                cuenta(9, "10", "500", "5.00"));

        assertThat(clasificado.causa()).isEqualTo(AMBIGUO);
        assertThat(relacionadas(clasificado)).containsExactly(7L, 8L);
        assertThat(clasificado.valorRelacionado()).isEqualTo(Money.de("40.00"));
    }

    @Test
    @DisplayName("AMBIGUO: el mismo vale repetido en el archivo del banco, haya o no cuenta por cobrar")
    void ambiguoEnElBanco() {
        List<Clasificado> clasificados = ClasificadorDeRechazos.clasificar(
                List.of(
                        vale(1, "10", "500", "20.00"),
                        vale(2, "10", "500", "20.00"),
                        vale(3, "11", "500", "20.00"),
                        vale(4, "11", "500", "20.00")),
                List.of(cuenta(7, "10", "500", "20.00")));

        assertThat(clasificados).extracting(Clasificado::causa).containsOnly(AMBIGUO);
        assertThat(clasificados).extracting(Clasificado::igualesEnElBanco).containsOnly(2);
        assertThat(relacionadas(clasificados.getFirst())).containsExactly(7L);
        assertThat(relacionadas(clasificados.getLast())).isEmpty();
    }

    @Test
    @DisplayName("SOLO_FECHA: el mismo lote, vale y valor, con otra fecha")
    void soloFecha() {
        Clasificado clasificado =
                clasificar(vale(1, "10", "500", "20.00"), cuenta(7, "10", "500", "20.00", DIA.plusDays(7)));

        assertThat(clasificado.causa()).isEqualTo(SOLO_FECHA);
        assertThat(relacionadas(clasificado)).containsExactly(7L);
    }

    @Test
    @DisplayName("COBRO_DIVIDIDO: varias cuentas por cobrar que suman exactamente el valor del vale")
    void cobroDividido() {
        Clasificado clasificado = clasificar(
                vale(1, "10", "500", "20.00"), cuenta(7, "10", "500", "12.35"), cuenta(8, "10", "500", "7.65"));

        assertThat(clasificado.causa()).isEqualTo(COBRO_DIVIDIDO);
        assertThat(relacionadas(clasificado)).containsExactly(7L, 8L);
        assertThat(clasificado.valorRelacionado()).isEqualTo(Money.de("20.00"));
    }

    @Test
    @DisplayName("VALOR_DISTINTO: el mismo lote y vale por otro valor, también si varias no suman por un centavo")
    void valorDistinto() {
        Clasificado una = clasificar(vale(1, "10", "500", "20.00"), cuenta(7, "10", "500", "19.99"));
        Clasificado varias = clasificar(
                vale(1, "10", "500", "20.00"), cuenta(7, "10", "500", "12.35"), cuenta(8, "10", "500", "7.64"));

        assertThat(una.causa()).isEqualTo(VALOR_DISTINTO);
        assertThat(una.valorRelacionado()).isEqualTo(Money.de("19.99"));
        assertThat(varias.causa()).isEqualTo(VALOR_DISTINTO);
    }

    @Test
    @DisplayName("VALE_DISTINTO: el mismo lote, valor y fecha con otro vale; con otra fecha ya no")
    void valeDistinto() {
        Clasificado clasificado = clasificar(vale(1, "10", "500", "20.00"), cuenta(7, "10", "501", "20.00"));
        Clasificado otroDia =
                clasificar(vale(1, "10", "500", "20.00"), cuenta(7, "10", "501", "20.00", DIA.plusDays(1)));

        assertThat(clasificado.causa()).isEqualTo(VALE_DISTINTO);
        assertThat(relacionadas(clasificado)).containsExactly(7L);
        assertThat(otroDia.causa()).isEqualTo(SIN_REGISTRO_AX);
        assertThat(otroDia.relacionadas()).isEmpty();
    }

    @Test
    @DisplayName("SIN_REGISTRO_AX: nada parecido, y tampoco con el mismo vale en otro lote o sin lote")
    void sinRegistro() {
        Clasificado clasificado = clasificar(vale(1, "10", "500", "20.00"), cuenta(7, "11", "500", "20.00"));
        Clasificado sinLote = clasificar(vale(1, null, "500", "20.00"), cuenta(7, null, "500", "20.00"));

        assertThat(clasificado.causa()).isEqualTo(SIN_REGISTRO_AX);
        assertThat(clasificado.valorRelacionado()).isEqualTo(Money.CERO);
        assertThat(sinLote.causa()).isEqualTo(SIN_REGISTRO_AX);
    }

    @Test
    @DisplayName(
            "Una sola cuenta por cobrar igual que no quedó cruzada se relaciona y se avisa: ninguna regla la describe")
    void unaIgualSinCruzar() {
        Clasificado clasificado = clasificar(vale(1, "10", "500", "20.00"), cuenta(7, "10", "500", "20.00"));

        assertThat(clasificado.causa()).isEqualTo(SIN_REGISTRO_AX);
        assertThat(clasificado.hayUnaIgual()).isTrue();
        assertThat(relacionadas(clasificado)).containsExactly(7L);
    }

    @Test
    @DisplayName("Un vale que no entró en el cruce conserva su causa y no cuenta como repetido de otro")
    void fueraDelCruce() {
        ValeSinConciliar rechazado =
                new ValeSinConciliar(1, "10", "500", Money.de("20.00"), DIA, Optional.of(RECHAZO_LIQUIDADOR));
        ValeSinConciliar formula =
                new ValeSinConciliar(2, "12", "500", Money.de("20.00"), DIA, Optional.of(FORMULA_INCUMPLIDA));

        List<Clasificado> clasificados = ClasificadorDeRechazos.clasificar(
                List.of(rechazado, formula, vale(3, "10", "500", "20.00")),
                List.of(cuenta(7, "10", "500", "20.00", DIA.plusDays(1))));

        assertThat(clasificados)
                .extracting(Clasificado::causa)
                .containsExactly(RECHAZO_LIQUIDADOR, FORMULA_INCUMPLIDA, SOLO_FECHA);
        assertThat(relacionadas(clasificados.getFirst())).containsExactly(7L);
    }

    @Test
    @DisplayName("No recorre todas las cuentas por cobrar para cada vale: 30.000 contra 60.000 en segundos")
    void volumen() {
        List<ValeSinConciliar> vales = new ArrayList<>();
        List<CuentaSinConciliar> cuentas = new ArrayList<>();
        for (int n = 0; n < 30_000; n++) {
            vales.add(vale(n, "L" + n % 300, "V" + n, "10.00"));
            cuentas.add(cuenta(n, "L" + n % 300, "V" + n, "10.01"));
            cuentas.add(cuenta(100_000L + n, "L" + n % 300, "X" + n, "3.00"));
        }

        List<Clasificado> clasificados = Assertions.assertTimeout(
                Duration.ofSeconds(10), () -> ClasificadorDeRechazos.clasificar(vales, cuentas));

        assertThat(clasificados).extracting(Clasificado::causa).containsOnly(VALOR_DISTINTO);
    }
}
