package com.veris.conciliacion.core.matching;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.veris.conciliacion.core.calculation.CatalogoDeCausales;
import com.veris.conciliacion.core.calculation.CausalExplicada;
import com.veris.conciliacion.core.canonical.Money;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.Colision;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.Conciliado;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.DiferenciaDeValor;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.Propuesto;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.SinRegistro;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/** Lo no cruzado, con su motivo del catálogo y sin datos del registro (HU-036). Valores inventados. */
@DisplayName("Errores del cruce (HU-036)")
class ErrorDelVoucherTest {

    private static final PartidaCandidata PARTIDA = new PartidaCandidata(
            10, "h10", Map.of("lote", "777", "voucher", "4521", "autorizacion", "99881"), Money.de("25.51"), true);

    private static final PartidaCandidata OTRA = new PartidaCandidata(
            11, "h11", Map.of("lote", "777", "voucher", "4521", "autorizacion", "99881"), Money.de("12.00"), true);

    private static final PartidaCandidata TERCERA = new PartidaCandidata(
            12, "h12", Map.of("lote", "777", "voucher", "4521", "autorizacion", "99881"), Money.de("30.00"), true);

    private static final List<String> NIVEL_1 = List.of("lote", "voucher", "autorizacion");

    private static final List<String> NIVEL_2 = List.of("lote", "voucher", "valor_total", "fecha_vale");

    private static PartidaCandidata gemela(long id) {
        return new PartidaCandidata(
                id,
                "repetida",
                Map.of("lote", "777", "voucher", "4521", "autorizacion", "99881"),
                Money.de("25.51"),
                false);
    }

    private static String detalle(
            CausaDeColision causa, List<String> llaves, int conSuImporte, PartidaCandidata... candidatas) {
        return ErrorDelVoucher.de(new Colision(3, List.of(candidatas), "nivel", causa, llaves, conSuImporte))
                .orElseThrow()
                .detalle();
    }

    @Test
    @DisplayName("CP-036-01-2 Ningún vale no cruzado queda sin motivo; el conciliado y el propuesto no tienen error")
    void cadaResultadoConSuMotivo() {
        assertThat(ErrorDelVoucher.de(new Conciliado(1, PARTIDA, "vale-cxc"))).isEmpty();
        assertThat(ErrorDelVoucher.de(new Propuesto(7, PARTIDA, "vale-cxc-por-fecha")))
                .as("un cruce propuesto espera a una persona: no es un error")
                .isEmpty();
        assertThat(ErrorDelVoucher.de(new SinRegistro(2))).hasValueSatisfying(error -> {
            assertThat(error.motivo()).isEqualTo(MotivoDeError.SIN_REGISTRO);
            assertThat(error.candidatos()).isEmpty();
        });
        assertThat(ErrorDelVoucher.de(new Colision(
                        3, List.of(PARTIDA, OTRA), "vale-cxc", CausaDeColision.VARIAS_CANDIDATAS, NIVEL_1, 0)))
                .hasValueSatisfying(error -> {
                    assertThat(error.motivo()).isEqualTo(MotivoDeError.COLISION);
                    assertThat(error.candidatos()).containsExactly(PARTIDA, OTRA);
                });
        assertThat(ErrorDelVoucher.de(new DiferenciaDeValor(4, PARTIDA, Money.de("-0.01"), "vale-cxc")))
                .hasValueSatisfying(error -> {
                    assertThat(error.motivo()).isEqualTo(MotivoDeError.DIF_VALOR_CENTAVOS);
                    assertThat(error.detalle())
                            .isEqualTo("Su cuenta por cobrar en el ERP tiene otro importe: el vale es 0.01 menor"
                                    + " (liquidador − ERP: -0.01).");
                    assertThat(error.candidatos()).containsExactly(PARTIDA);
                });
        assertThat(ErrorDelVoucher.de(new DiferenciaDeValor(6, PARTIDA, Money.de("5.00"), "vale-cxc")))
                .hasValueSatisfying(error -> assertThat(error.detalle())
                        .isEqualTo("Su cuenta por cobrar en el ERP tiene otro importe: el vale es 5.00 mayor"
                                + " (liquidador − ERP: 5.00)."));
    }

    @Test
    @DisplayName("CP-036-01-4 «Sin registro» dice con qué se buscó la cuenta por cobrar, nivel a nivel, sin «llaves»"
            + " ni «carga sellada» (AP-272)")
    void detalleSinRegistro() {
        List<NivelDeCruce> niveles = List.of(
                new NivelDeCruce("vale-cxc", false, NIVEL_1, false),
                new NivelDeCruce("vale-cxc-por-fecha", true, NIVEL_2, true));

        assertThat(ErrorDelVoucher.de(new SinRegistro(2), niveles).orElseThrow().detalle())
                .isEqualTo(
                        "No hay en el reporte del ERP ninguna cuenta por cobrar sin cruzar con el mismo lote, número de vale y"
                                + " autorización que este vale, ni con el mismo lote, número de vale, valor y fecha.");
        assertThat(ErrorDelVoucher.de(new SinRegistro(2), List.of(niveles.getFirst()))
                        .orElseThrow()
                        .detalle())
                .isEqualTo(
                        "No hay en el reporte del ERP ninguna cuenta por cobrar sin cruzar con el mismo lote, número de vale y"
                                + " autorización que este vale.");
        assertThat(ErrorDelVoucher.de(new SinRegistro(2)).orElseThrow().detalle())
                .as("sin los niveles, una frase general")
                .isEqualTo(
                        "No hay en el reporte del ERP ninguna cuenta por cobrar sin cruzar que coincida con este vale.");
    }

    @Test
    @DisplayName("CP-036-01-5 El vale que no cumple las fórmulas del pack queda con su motivo, que nombra las fórmulas"
            + " y no las cifras, sin candidatos (AP-293, D-P2 a)")
    void formulaIncumplida() {
        ErrorDelVoucher una = ErrorDelVoucher.formulaIncumplida(7L, List.of("total-vale"));
        ErrorDelVoucher dos = ErrorDelVoucher.formulaIncumplida(8L, List.of("total-vale", "otra"));

        assertThat(una.motivo()).isEqualTo(MotivoDeError.FORMULA_INCUMPLIDA);
        assertThat(una.candidatos()).isEmpty();
        assertThat(una.detalle())
                .isEqualTo("Las cifras de este vale en el archivo del liquidador no cumplen la fórmula «total-vale»"
                        + " del pack: suma en lo que paga el banco, pero no entra en el cruce con el ERP.")
                .doesNotContainPattern("[0-9]");
        assertThat(dos.detalle()).contains("no cumplen las fórmulas «total-vale», «otra» del pack");
        assertThatThrownBy(() -> ErrorDelVoucher.formulaIncumplida(9L, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("DEC-008 §2.4 Un vale rechazado por el liquidador queda con su motivo, sin candidatos")
    void rechazo() {
        ErrorDelVoucher error = ErrorDelVoucher.rechazo(5, Optional.empty());

        assertThat(error.voucherId()).isEqualTo(5);
        assertThat(error.motivo()).isEqualTo(MotivoDeError.RECHAZO_BANCO);
        assertThat(error.candidatos()).isEmpty();
        assertThat(error.detalle())
                .as("sin causal, el pack decide el rechazo con otro campo")
                .isEqualTo("Rechazado por el liquidador: no entra en el cruce");
    }

    @Nested
    @DisplayName("HU-035 El detalle del rechazo explica su causal con el catálogo del liquidador (AP-280)")
    class CausalDelRechazo {

        private final Optional<CatalogoDeCausales> catalogo = Optional.of(CatalogoDeCausales.de(List.of(
                new CatalogoDeCausales.Causal("1", "PRODUCTO ESPECIAL", "PROD. ESPECIAL"),
                new CatalogoDeCausales.Causal("18", ".", "."),
                new CatalogoDeCausales.Causal("28", "Autorizacion negada", "AUTORIZA.NEGADA"))));

        private String detalle(String causal, Optional<CatalogoDeCausales> catalogoDelPack) {
            return ErrorDelVoucher.rechazo(5, CausalExplicada.de(causal, catalogoDelPack))
                    .detalle();
        }

        @Test
        @DisplayName(
                "CP-035-02-1 Una causal del catálogo lleva su descripción, tal como la escribió el liquidador (D2)")
        void enElCatalogo() {
            assertThat(detalle("28", catalogo))
                    .isEqualTo("Rechazado por el liquidador con la causal 28, «Autorizacion negada»: no entra en el"
                            + " cruce");
            assertThat(detalle(" 01 ", catalogo))
                    .as("el código se compara sin espacios ni ceros a la izquierda; se muestra como vino")
                    .isEqualTo("Rechazado por el liquidador con la causal 01, «PRODUCTO ESPECIAL»: no entra en el"
                            + " cruce");
        }

        @Test
        @DisplayName("CP-035-02-2 Una causal del catálogo sin descripción lo dice (D3)")
        void sinDescripcion() {
            assertThat(detalle("18", catalogo))
                    .isEqualTo("Rechazado por el liquidador con la causal 18 (sin descripción en el catálogo): no"
                            + " entra en el cruce");
        }

        @Test
        @DisplayName("CP-035-03-1 Una causal fuera del catálogo se rechaza igual y queda observada (D1)")
        void fueraDelCatalogo() {
            ErrorDelVoucher error = ErrorDelVoucher.rechazo(5, CausalExplicada.de("26", catalogo));

            assertThat(error.motivo()).isEqualTo(MotivoDeError.RECHAZO_BANCO);
            assertThat(error.detalle())
                    .isEqualTo("Rechazado por el liquidador con la causal 26, que no está en su catálogo de causales:"
                            + " no entra en el cruce. Confírmela con el liquidador");
        }

        @Test
        @DisplayName("CP-035-02-3 Un pack sin catálogo dice la causal sin describirla")
        void sinCatalogo() {
            assertThat(detalle("26", Optional.empty()))
                    .isEqualTo("Rechazado por el liquidador con la causal 26: no entra en el cruce");
            assertThat(CausalExplicada.de("  ", catalogo))
                    .as("una causal en blanco no es una causal")
                    .isEmpty();
        }
    }

    @Test
    @DisplayName(
            "CP-021-01-23 Las líneas que suman el importe del vale quedan como «Partida en varias líneas», con todas"
                    + " sus candidatas, para que decida la analista (AP-364)")
    void partidaEnVariasLineas() {
        assertThat(ErrorDelVoucher.de(new Colision(
                        3, List.of(PARTIDA, OTRA), "vale-cxc", CausaDeColision.SUMAN_EL_IMPORTE, NIVEL_1, 0)))
                .hasValueSatisfying(error -> {
                    assertThat(error.motivo()).isEqualTo(MotivoDeError.PARTIDA_EN_VARIAS_LINEAS);
                    assertThat(error.candidatos()).containsExactly(PARTIDA, OTRA);
                    assertThat(error.detalle())
                            .isEqualTo(
                                    "Hay 2 cuentas por cobrar en el ERP con el mismo lote, número de vale y autorización"
                                            + " que este vale. Ninguna tiene su importe, pero juntas lo suman exactamente: puede"
                                            + " ser el mismo cobro registrado en varias líneas. El motor no las concilia: lo"
                                            + " decide la analista.");
                });
        assertThat(ErrorDelVoucher.de(new Colision(
                        3, List.of(PARTIDA, OTRA), "vale-cxc", CausaDeColision.VARIAS_CANDIDATAS, NIVEL_1, 0)))
                .as("si no suman, sigue siendo una colisión")
                .hasValueSatisfying(error -> assertThat(error.motivo()).isEqualTo(MotivoDeError.COLISION));
    }

    @Test
    @DisplayName("HU-036 El detalle no lleva las llaves ni datos del registro, solo cifras")
    void detalleSinDatosDelRegistro() {
        assertThat(detalle(CausaDeColision.VARIAS_CANDIDATAS, NIVEL_1, 0, PARTIDA, OTRA))
                .doesNotContain("777", "4521", "99881", "25.51");
    }

    @Test
    @DisplayName("CP-021-01-13 El detalle de una colisión dice qué pasó con palabras de la analista, según su causa;"
            + " sin «colisión», «llaves» ni códigos de reglas (AP-271)")
    void detalleDeLaColision() {
        assertThat(detalle(CausaDeColision.VARIAS_CANDIDATAS, NIVEL_1, 0, PARTIDA, OTRA))
                .isEqualTo(
                        "Hay 2 cuentas por cobrar en el ERP con el mismo lote, número de vale y autorización que este vale, y"
                                + " ninguna tiene su importe. El motor no elige entre ellas.");
        assertThat(detalle(CausaDeColision.VARIAS_CANDIDATAS, NIVEL_2, 2, PARTIDA, OTRA))
                .isEqualTo(
                        "Hay 2 cuentas por cobrar en el ERP con el mismo lote, número de vale, valor y fecha que este vale, y"
                                + " las 2 tienen su importe. El motor no elige entre ellas.");
        assertThat(detalle(CausaDeColision.VARIAS_CANDIDATAS, NIVEL_1, 2, PARTIDA, OTRA, TERCERA))
                .isEqualTo(
                        "Hay 3 cuentas por cobrar en el ERP con el mismo lote, número de vale y autorización que este vale, y"
                                + " 2 de ellas tienen su importe. El motor no elige entre ellas.");
        assertThat(detalle(CausaDeColision.REPETIDA_EN_EL_REPORTE, NIVEL_1, 2, gemela(20), gemela(21)))
                .isEqualTo(
                        "La cuenta por cobrar de este vale está repetida en el reporte del ERP: aparece 2 veces, con el"
                                + " mismo asiento e importe. El motor no sabe cuál cerrar.");
        assertThat(detalle(CausaDeColision.REPETIDA_EN_EL_REPORTE, NIVEL_1, 1, gemela(20)))
                .as("su gemela pudo quedar fuera del universo")
                .isEqualTo(
                        "La cuenta por cobrar de este vale está repetida en el reporte del ERP, con el mismo asiento e"
                                + " importe. El motor no sabe cuál cerrar.");
        assertThat(detalle(CausaDeColision.COMPARTIDA_CON_OTRO_VALE, NIVEL_1, 1, PARTIDA))
                .isEqualTo(
                        "Otro vale del corte tiene el mismo lote, número de vale y autorización, y los dos apuntan a la misma"
                                + " cuenta por cobrar. El motor no la asigna a ninguno.");
        assertThat(detalle(CausaDeColision.COMPARTIDA_CON_OTRO_VALE, NIVEL_1, 1, PARTIDA, OTRA))
                .isEqualTo(
                        "Otro vale del corte tiene el mismo lote, número de vale y autorización, y los dos apuntan a las"
                                + " mismas cuentas por cobrar. El motor no las asigna a ninguno.");
        for (CausaDeColision causa : CausaDeColision.values()) {
            assertThat(detalle(causa, NIVEL_1, 0, PARTIDA, OTRA))
                    .doesNotContainIgnoringCase("colisi")
                    .doesNotContain("llaves", "RB-");
        }
    }
}
