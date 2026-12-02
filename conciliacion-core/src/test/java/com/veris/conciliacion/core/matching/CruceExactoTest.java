package com.veris.conciliacion.core.matching;

import static org.assertj.core.api.Assertions.assertThat;

import com.veris.conciliacion.core.canonical.Money;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.Colision;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.Conciliado;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.DiferenciaDeValor;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.SinRegistro;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * El cruce exacto por las llaves del liquidador contra las cuentas por cobrar de todos los bancos (HU-019, HU-021;
 * AP-186, AP-191). Llaves y valores inventados.
 */
@DisplayName("Cruce exacto (HU-019, HU-021)")
class CruceExactoTest {

    private static VoucherACruzar vale(long id, String valor, String... llave) {
        return new VoucherACruzar(id, LlaveDeCruce.de(Arrays.asList(llave)), Money.de(valor));
    }

    private static PartidaCandidata partida(long id, String valor, String... llave) {
        return new PartidaCandidata(id, "h" + id, LlaveDeCruce.de(Arrays.asList(llave)), Money.de(valor));
    }

    @Test
    @DisplayName("CP-019-01-1 Un vale con su cuenta por cobrar, de cualquier banco, mismas llaves y valor: conciliado")
    void conciliado() {
        PartidaCandidata suya = partida(10, "25.50", "777", "4521", "99881");

        List<ResultadoDeCruce> resultados = CruceExacto.cruzar(
                List.of(vale(1, "25.50", "777", "4521", "99881")),
                List.of(suya, partida(11, "25.50", "777", "4522", "99881")));

        assertThat(resultados).containsExactly(new Conciliado(1, suya));
    }

    @Test
    @DisplayName("CP-036-01-1 Sin ninguna cuenta por cobrar con sus llaves: sin registro")
    void sinRegistro() {
        assertThat(CruceExacto.cruzar(
                        List.of(vale(1, "25.50", "777", "4521", "99881")),
                        List.of(partida(10, "25.50", "777", "4521", "99882"))))
                .containsExactly(new SinRegistro(1));
    }

    @Test
    @DisplayName(
            "AP-191 Mismas llaves y otro valor: no se concilia, y queda la diferencia exacta, liquidador − ERP, de cualquier importe")
    void diferenciaDeValor() {
        PartidaCandidata centavo = partida(10, "25.51", "777", "4521", "99881");
        PartidaCandidata dolares = partida(11, "10.00", "888", "1", "2");

        assertThat(CruceExacto.cruzar(
                        List.of(vale(1, "25.50", "777", "4521", "99881"), vale(2, "15.00", "888", "1", "2")),
                        List.of(centavo, dolares)))
                .containsExactly(
                        new DiferenciaDeValor(1, centavo, Money.de("-0.01")),
                        new DiferenciaDeValor(2, dolares, Money.de("5.00")));
    }

    @Test
    @DisplayName("CP-021-01-1 Un vale con dos cuentas por cobrar candidatas no se concilia: colisión, con las dos")
    void dosCandidatas() {
        PartidaCandidata una = partida(11, "25.50", "777", "4521", "99881");
        PartidaCandidata otra = partida(10, "25.50", "777", "4521", "99881");

        List<ResultadoDeCruce> resultados =
                CruceExacto.cruzar(List.of(vale(1, "25.50", "777", "4521", "99881")), List.of(una, otra));

        assertThat(resultados)
                .singleElement()
                .isInstanceOfSatisfying(
                        Colision.class,
                        colision -> assertThat(colision.candidatos())
                                .as("en orden de id: el resultado no depende del orden de llegada")
                                .containsExactly(otra, una));
    }

    @Test
    @DisplayName("CP-019-03-1 Una cuenta por cobrar candidata de dos vales no se asigna a ninguno: colisión (RB-33)")
    void unaPartidaParaDosVales() {
        PartidaCandidata compartida = partida(10, "25.50", "777", "4521", "99881");

        List<ResultadoDeCruce> resultados = CruceExacto.cruzar(
                List.of(vale(2, "25.50", "777", "4521", "99881"), vale(1, "25.50", "777", "4521", "99881")),
                List.of(compartida));

        assertThat(resultados).extracting(ResultadoDeCruce::voucherId).containsExactly(1L, 2L);
        assertThat(resultados)
                .allSatisfy(resultado -> assertThat(resultado)
                        .isInstanceOfSatisfying(
                                Colision.class,
                                colision -> assertThat(colision.candidatos()).containsExactly(compartida)));
    }

    @Test
    @DisplayName("AP-191 Un vale con una llave vacía no busca: sin registro, aunque haya partidas con llaves vacías")
    void llaveIncompleta() {
        assertThat(CruceExacto.cruzar(
                        List.of(vale(1, "25.50", "777", null, "99881"), vale(2, "25.50", "777", "", "99881")),
                        List.of(partida(10, "25.50", "777", null, "99881"), partida(11, "25.50", "777", "", "99881"))))
                .containsExactly(new SinRegistro(1), new SinRegistro(2));
    }

    @Test
    @DisplayName("CP-021-02-1 Con los registros en cualquier orden, el resultado es el mismo")
    void mismoResultadoEnCualquierOrden() {
        List<VoucherACruzar> vales = new ArrayList<>();
        List<PartidaCandidata> partidas = new ArrayList<>();
        for (int i = 1; i <= 40; i++) {
            String voucher = Integer.toString(1000 + i % 30);
            vales.add(vale(i, i % 7 == 0 ? "9.99" : "10.00", "777", voucher, "5"));
            if (i % 5 != 0) {
                partidas.add(partida(100 + i, "10.00", "777", voucher, "5"));
            }
        }
        List<ResultadoDeCruce> esperado = CruceExacto.cruzar(vales, partidas);

        Random azar = new Random(7);
        for (int vuelta = 0; vuelta < 5; vuelta++) {
            List<VoucherACruzar> otrosVales = new ArrayList<>(vales);
            List<PartidaCandidata> otrasPartidas = new ArrayList<>(partidas);
            Collections.shuffle(otrosVales, azar);
            Collections.shuffle(otrasPartidas, azar);

            assertThat(CruceExacto.cruzar(otrosVales, otrasPartidas)).isEqualTo(esperado);
        }
        assertThat(esperado)
                .extracting(resultado -> resultado.getClass().getSimpleName())
                .contains("Conciliado", "Colision", "SinRegistro", "DiferenciaDeValor");
    }

    @Test
    @DisplayName("CP-019-03-2 Ninguna cuenta por cobrar queda conciliada con dos vales")
    void ningunaPartidaDosVeces() {
        List<VoucherACruzar> vales = new ArrayList<>();
        List<PartidaCandidata> partidas = new ArrayList<>();
        for (int i = 1; i <= 30; i++) {
            vales.add(vale(i, "10.00", "1", Integer.toString(i % 12), "5"));
            partidas.add(partida(100 + i, "10.00", "1", Integer.toString(i % 17), "5"));
        }

        List<Long> asignadas = CruceExacto.cruzar(vales, partidas).stream()
                .filter(Conciliado.class::isInstance)
                .map(resultado -> ((Conciliado) resultado).partida().id())
                .toList();

        assertThat(asignadas).doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("HU-019 Las llaves comparan su valor normalizado: '0777' no es '777' si el pack no lo normaliza")
    void llavesSeComparanTalCual() {
        assertThat(LlaveDeCruce.de(List.of("777", "1")).equals(LlaveDeCruce.de(List.of("0777", "1"))))
                .isFalse();
        assertThat(LlaveDeCruce.de(List.of("777", "1"))).isEqualTo(LlaveDeCruce.de(List.of("777", "1")));
        assertThat(LlaveDeCruce.de(List.of("777", " ")).completa()).isFalse();
    }
}
