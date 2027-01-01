package com.veris.conciliacion.core.matching;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.veris.conciliacion.core.canonical.Money;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.Colision;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.Conciliado;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.DiferenciaDeValor;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.Propuesto;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.SinRegistro;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * El cruce de los vales contra las cuentas por cobrar de todos los bancos, por los niveles del liquidador y en su orden
 * (HU-019, HU-020, HU-021; AP-186, AP-191, AP-261). Llaves y valores inventados.
 */
@DisplayName("Cruce en cascada (HU-019, HU-020, HU-021)")
class CruceEnCascadaTest {

    private static final String FECHA = "2026-11-17";

    private static final NivelDeCruce EXACTO =
            new NivelDeCruce("vale-cxc", false, List.of("lote", "voucher", "autorizacion"), false);

    private static final NivelDeCruce SIN_AUTORIZACION =
            new NivelDeCruce("vale-cxc-por-fecha", true, List.of("lote", "voucher", "valor_total", "fecha_vale"), true);

    /** El mismo nivel exacto, que además señala el vale registrado en varias líneas (AP-364). */
    private static final NivelDeCruce EXACTO_VARIAS_LINEAS =
            new NivelDeCruce("vale-cxc", false, List.of("lote", "voucher", "autorizacion"), false, true);

    private static final List<NivelDeCruce> UN_NIVEL = List.of(EXACTO);

    private static final List<NivelDeCruce> DOS_NIVELES = List.of(EXACTO, SIN_AUTORIZACION);

    /** El cruce sin ningún par rechazado por una persona. */
    private static List<ResultadoDeCruce> cruzar(
            List<VoucherACruzar> vales, List<PartidaCandidata> universo, List<NivelDeCruce> niveles) {
        return CruceEnCascada.cruzar(vales, universo, niveles, Map.of());
    }

    private static Map<String, String> llaves(String valor, String fecha, String... llave) {
        Map<String, String> llaves = new HashMap<>();
        llaves.put("lote", llave[0]);
        llaves.put("voucher", llave[1]);
        llaves.put("autorizacion", llave[2]);
        llaves.put("valor_total", valor);
        llaves.put("fecha_vale", fecha);
        return llaves;
    }

    private static VoucherACruzar vale(long id, String valor, String... llave) {
        return valeDel(id, valor, FECHA, llave);
    }

    private static VoucherACruzar valeDel(long id, String valor, String fecha, String... llave) {
        return new VoucherACruzar(id, llaves(valor, fecha, llave), Money.de(valor));
    }

    private static PartidaCandidata partida(long id, String valor, String... llave) {
        return partidaDel(id, valor, FECHA, llave);
    }

    private static PartidaCandidata partidaDel(long id, String valor, String fecha, String... llave) {
        return new PartidaCandidata(id, "h" + id, llaves(valor, fecha, llave), Money.de(valor), true);
    }

    /** La colisión que se espera, con su causa y cuántas candidatas tienen el importe del vale (AP-271). */
    private static Colision colision(
            long vale, NivelDeCruce nivel, CausaDeColision causa, int conSuImporte, PartidaCandidata... candidatas) {
        return new Colision(vale, List.of(candidatas), nivel.id(), causa, nivel.llaves(), conSuImporte);
    }

    private static PartidaCandidata repetida(long id, String valor, String... llave) {
        return new PartidaCandidata(id, "repetida", llaves(valor, FECHA, llave), Money.de(valor), false);
    }

    @Test
    @DisplayName("CP-019-01-1 Un vale con su cuenta por cobrar, de cualquier banco, mismas llaves y valor: conciliado")
    void conciliado() {
        PartidaCandidata suya = partida(10, "25.50", "777", "4521", "99881");

        List<ResultadoDeCruce> resultados = cruzar(
                List.of(vale(1, "25.50", "777", "4521", "99881")),
                List.of(suya, partida(11, "25.50", "777", "4522", "99881")),
                UN_NIVEL);

        assertThat(resultados).containsExactly(new Conciliado(1, suya, "vale-cxc"));
    }

    @Test
    @DisplayName("CP-036-01-1 Sin ninguna cuenta por cobrar con sus llaves: sin registro")
    void sinRegistro() {
        assertThat(cruzar(
                        List.of(vale(1, "25.50", "777", "4521", "99881")),
                        List.of(partida(10, "25.50", "777", "4521", "99882")),
                        UN_NIVEL))
                .containsExactly(new SinRegistro(1));
    }

    @Test
    @DisplayName(
            "AP-191 Mismas llaves y otro valor: no se concilia, y queda la diferencia exacta, liquidador − ERP, de cualquier importe")
    void diferenciaDeValor() {
        PartidaCandidata centavo = partida(10, "25.51", "777", "4521", "99881");
        PartidaCandidata dolares = partida(11, "10.00", "888", "1", "2");

        assertThat(cruzar(
                        List.of(vale(1, "25.50", "777", "4521", "99881"), vale(2, "15.00", "888", "1", "2")),
                        List.of(centavo, dolares),
                        UN_NIVEL))
                .containsExactly(
                        new DiferenciaDeValor(1, centavo, Money.de("-0.01"), "vale-cxc"),
                        new DiferenciaDeValor(2, dolares, Money.de("5.00"), "vale-cxc"));
    }

    @Test
    @DisplayName("CP-021-01-1 Un vale con dos cuentas por cobrar candidatas no se concilia: colisión, con las dos")
    void dosCandidatas() {
        PartidaCandidata una = partida(11, "25.50", "777", "4521", "99881");
        PartidaCandidata otra = partida(10, "25.50", "777", "4521", "99881");

        List<ResultadoDeCruce> resultados =
                cruzar(List.of(vale(1, "25.50", "777", "4521", "99881")), List.of(una, otra), UN_NIVEL);

        assertThat(resultados)
                .singleElement()
                .isEqualTo(colision(1, EXACTO, CausaDeColision.VARIAS_CANDIDATAS, 2, otra, una));
    }

    @Test
    @DisplayName("CP-021-01-2 Una cuenta por cobrar repetida en el reporte nunca se concilia sola: colisión, con ella")
    void partidaRepetidaEnElReporte() {
        PartidaCandidata sola = repetida(10, "25.50", "777", "4521", "99881");

        assertThat(cruzar(List.of(vale(1, "25.50", "777", "4521", "99881")), List.of(sola), DOS_NIVELES))
                .as("su gemela pudo quedar fuera del universo: el motor no elige (DEC-006 p. 2)")
                .containsExactly(colision(1, EXACTO, CausaDeColision.REPETIDA_EN_EL_REPORTE, 1, sola));
    }

    @Test
    @DisplayName("CP-019-03-1 Una cuenta por cobrar candidata de dos vales no se asigna a ninguno: colisión (RB-33)")
    void unaPartidaParaDosVales() {
        PartidaCandidata compartida = partida(10, "25.50", "777", "4521", "99881");

        List<ResultadoDeCruce> resultados = cruzar(
                List.of(vale(2, "25.50", "777", "4521", "99881"), vale(1, "25.50", "777", "4521", "99881")),
                List.of(compartida),
                UN_NIVEL);

        assertThat(resultados).extracting(ResultadoDeCruce::voucherId).containsExactly(1L, 2L);
        assertThat(resultados)
                .containsExactly(
                        colision(1, EXACTO, CausaDeColision.COMPARTIDA_CON_OTRO_VALE, 1, compartida),
                        colision(2, EXACTO, CausaDeColision.COMPARTIDA_CON_OTRO_VALE, 1, compartida));
    }

    @Test
    @DisplayName("AP-191 Un vale con una llave vacía no busca: sin registro, aunque haya partidas con llaves vacías")
    void llaveIncompleta() {
        assertThat(cruzar(
                        List.of(vale(1, "25.50", "777", null, "99881"), vale(2, "25.50", "777", "", "99881")),
                        List.of(partida(10, "25.50", "777", null, "99881"), partida(11, "25.50", "777", "", "99881")),
                        UN_NIVEL))
                .containsExactly(new SinRegistro(1), new SinRegistro(2));
    }

    @Test
    @DisplayName("CP-021-02-1 Con los registros en cualquier orden, el resultado es el mismo")
    void mismoResultadoEnCualquierOrden() {
        List<VoucherACruzar> vales = new ArrayList<>();
        List<PartidaCandidata> partidas = new ArrayList<>();
        for (int i = 1; i <= 60; i++) {
            String voucher = Integer.toString(1000 + i % 45);
            vales.add(vale(i, i % 7 == 0 ? "9.99" : "10.00", "777", voucher, "5"));
            if (i % 5 != 0) {
                partidas.add(partida(100 + i, "10.00", "777", voucher, i % 11 == 0 ? "6" : "5"));
            }
        }
        List<ResultadoDeCruce> esperado = cruzar(vales, partidas, DOS_NIVELES);

        Random azar = new Random(7);
        for (int vuelta = 0; vuelta < 5; vuelta++) {
            List<VoucherACruzar> otrosVales = new ArrayList<>(vales);
            List<PartidaCandidata> otrasPartidas = new ArrayList<>(partidas);
            Collections.shuffle(otrosVales, azar);
            Collections.shuffle(otrasPartidas, azar);

            assertThat(cruzar(otrosVales, otrasPartidas, DOS_NIVELES)).isEqualTo(esperado);
        }
        assertThat(esperado)
                .extracting(resultado -> resultado.getClass().getSimpleName())
                .contains("Conciliado", "Propuesto", "Colision", "SinRegistro", "DiferenciaDeValor");
    }

    @Test
    @DisplayName("CP-019-03-2 Ninguna cuenta por cobrar queda cruzada con dos vales, en ningún nivel")
    void ningunaPartidaDosVeces() {
        List<VoucherACruzar> vales = new ArrayList<>();
        List<PartidaCandidata> partidas = new ArrayList<>();
        // Vouchers 2 a 16 con dos cuentas por cobrar; 1 y 17 a 25 con una; 26 a 40 con ninguna
        for (int i = 1; i <= 40; i++) {
            vales.add(vale(i, "10.00", "1", Integer.toString(i), Integer.toString(i % 3)));
            partidas.add(partida(100 + i, "10.00", "1", Integer.toString(i % 25 + 1), "1"));
        }

        List<Long> asignadas = new ArrayList<>();
        for (ResultadoDeCruce resultado : cruzar(vales, partidas, DOS_NIVELES)) {
            if (resultado instanceof Conciliado conciliado) {
                asignadas.add(conciliado.partida().id());
            } else if (resultado instanceof Propuesto propuesto) {
                asignadas.add(propuesto.partida().id());
            }
        }

        assertThat(asignadas).hasSize(10).doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("HU-019 Las llaves comparan su valor normalizado: '0777' no es '777' si el pack no lo normaliza")
    void llavesSeComparanTalCual() {
        assertThat(new LlaveDeCruce(List.of("777", "1")).equals(new LlaveDeCruce(List.of("0777", "1"))))
                .isFalse();
        assertThat(new LlaveDeCruce(List.of("777", "1"))).isEqualTo(new LlaveDeCruce(List.of("777", "1")));
        assertThat(new LlaveDeCruce(List.of("777", " ")).completa()).isFalse();
    }

    @Test
    @DisplayName("HU-019 Un nivel sin id o sin llaves no es un nivel; uno débil siempre pide confirmación (D-3)")
    void nivelesNoValidos() {
        List<String> llaves = List.of("lote");
        assertThatThrownBy(() -> new NivelDeCruce(null, false, llaves, false))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new NivelDeCruce(" ", false, llaves, false))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new NivelDeCruce("sin-llaves", false, List.of(), false))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new NivelDeCruce("debil", true, llaves, false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("confirmación");
        assertThat(new NivelDeCruce("debil", true, llaves, true).requiereConfirmacion())
                .isTrue();
    }

    @Test
    @DisplayName("CP-019-02-1 Un vale que no cruza con el primer nivel se busca con el siguiente, y guarda su nivel")
    void segundoNivel() {
        PartidaCandidata exacta = partida(10, "25.50", "777", "4521", "99881");
        PartidaCandidata otraAutorizacion = partida(11, "40.00", "777", "4600", "11111");

        assertThat(cruzar(
                        List.of(vale(1, "25.50", "777", "4521", "99881"), vale(2, "40.00", "777", "4600", "22222")),
                        List.of(exacta, otraAutorizacion),
                        DOS_NIVELES))
                .containsExactly(
                        new Conciliado(1, exacta, "vale-cxc"),
                        new Propuesto(2, otraAutorizacion, "vale-cxc-por-fecha"));
    }

    @Test
    @DisplayName("CP-019-02-2 Un nivel que pide confirmación nunca concilia solo: propone (RB-26)")
    void nivelConConfirmacionPropone() {
        NivelDeCruce conConfirmacion = new NivelDeCruce("exacto-revisado", false, EXACTO.llaves(), true);
        PartidaCandidata suya = partida(10, "25.50", "777", "4521", "99881");

        assertThat(cruzar(List.of(vale(1, "25.50", "777", "4521", "99881")), List.of(suya), List.of(conConfirmacion)))
                .containsExactly(new Propuesto(1, suya, "exacto-revisado"));
    }

    @Test
    @DisplayName("CP-019-02-3 El segundo nivel exige el mismo valor y la misma fecha: sin tolerancia")
    void segundoNivelSinTolerancia() {
        assertThat(cruzar(
                        List.of(
                                vale(1, "40.00", "777", "4600", "22222"),
                                valeDel(2, "55.00", "2026-11-18", "777", "4700", "22222")),
                        List.of(
                                partida(10, "40.01", "777", "4600", "11111"),
                                partidaDel(11, "55.00", "2026-11-17", "777", "4700", "11111")),
                        DOS_NIVELES))
                .containsExactly(new SinRegistro(1), new SinRegistro(2));
    }

    @Test
    @DisplayName("CP-019-02-4 Una cuenta por cobrar cruzada en un nivel no se ofrece en el siguiente")
    void loCruzadoNoPasaAlSiguienteNivel() {
        PartidaCandidata unica = partida(10, "25.50", "777", "4521", "99881");

        assertThat(cruzar(
                        List.of(vale(1, "25.50", "777", "4521", "99881"), vale(2, "25.50", "777", "4521", "55555")),
                        List.of(unica),
                        DOS_NIVELES))
                .containsExactly(new Conciliado(1, unica, "vale-cxc"), new SinRegistro(2));
    }

    @Test
    @DisplayName(
            "CP-019-02-5 Un vale con candidatas en un nivel no baja al siguiente: su colisión o su diferencia quedan")
    void conCandidatasNoBaja() {
        PartidaCandidata otroValor = partida(10, "30.00", "777", "4521", "99881");
        PartidaCandidata mismoValor = partida(11, "25.50", "777", "4521", "11111");

        assertThat(cruzar(
                        List.of(vale(1, "25.50", "777", "4521", "99881")), List.of(otroValor, mismoValor), DOS_NIVELES))
                .as("la autorización señala una cuenta por cobrar de otro valor: lo decide una persona")
                .containsExactly(new DiferenciaDeValor(1, otroValor, Money.de("-4.50"), "vale-cxc"));
    }

    @Test
    @DisplayName("CP-019-02-6 La candidata de un vale sin resolver no se ofrece a otro vale en un nivel más débil")
    void candidataReservada() {
        PartidaCandidata disputada = partida(10, "30.00", "777", "4521", "99881");

        assertThat(cruzar(
                        List.of(vale(1, "25.50", "777", "4521", "99881"), vale(2, "30.00", "777", "4521", "55555")),
                        List.of(disputada),
                        DOS_NIVELES))
                .containsExactly(
                        new DiferenciaDeValor(1, disputada, Money.de("-4.50"), "vale-cxc"), new SinRegistro(2));
    }

    @Test
    @DisplayName("CP-021-01-3 Dos candidatas en el segundo nivel: colisión, con las dos y su nivel")
    void colisionEnElSegundoNivel() {
        PartidaCandidata una = partida(10, "40.00", "777", "4600", "11111");
        PartidaCandidata otra = partida(11, "40.00", "777", "4600", "33333");

        assertThat(cruzar(List.of(vale(1, "40.00", "777", "4600", "22222")), List.of(otra, una), DOS_NIVELES))
                .containsExactly(colision(1, SIN_AUTORIZACION, CausaDeColision.VARIAS_CANDIDATAS, 2, una, otra));
    }

    @Test
    @DisplayName("CP-020-02-1 Un par que una persona rechazó no se vuelve a proponer; la cuenta por cobrar sigue libre"
            + " para otro vale")
    void parRechazado() {
        PartidaCandidata rechazada = partida(10, "40.00", "777", "4600", "11111");
        List<VoucherACruzar> vales =
                List.of(vale(1, "40.00", "777", "4600", "22222"), vale(2, "40.00", "777", "4600", "33333"));

        assertThat(CruceEnCascada.cruzar(
                        List.of(vales.getFirst()), List.of(rechazada), DOS_NIVELES, Map.of(1L, Set.of("h10"))))
                .as("sin otra candidata, el vale queda sin registro")
                .containsExactly(new SinRegistro(1));
        assertThat(CruceEnCascada.cruzar(vales, List.of(rechazada), DOS_NIVELES, Map.of(1L, Set.of("h10"))))
                .as("el rechazo es de ese par: otro vale sí puede cruzar con ella")
                .containsExactly(new SinRegistro(1), new Propuesto(2, rechazada, "vale-cxc-por-fecha"));
        assertThat(cruzar(vales, List.of(rechazada), DOS_NIVELES))
                .as("sin el rechazo, los dos vales compiten por ella")
                .allSatisfy(resultado -> assertThat(resultado).isInstanceOf(Colision.class));
    }

    @Test
    @DisplayName("CP-021-01-5 Varias candidatas y solo una con el importe del vale: el motor la propone a una persona,"
            + " con las otras, aunque el nivel concilie solo; en cualquier orden (AP-266)")
    void soloUnaConSuImporte() {
        PartidaCandidata suya = partida(10, "25.50", "777", "4521", "99881");
        PartidaCandidata menor = partida(11, "12.75", "777", "4521", "99881");
        PartidaCandidata mayor = partida(12, "30.00", "777", "4521", "99881");
        VoucherACruzar vale = vale(1, "25.50", "777", "4521", "99881");

        List<ResultadoDeCruce> resultados = cruzar(List.of(vale), List.of(mayor, suya, menor), UN_NIVEL);

        assertThat(resultados).containsExactly(new Propuesto(1, suya, "vale-cxc", List.of(menor, mayor)));
        assertThat(((Propuesto) resultados.getFirst()).porImporte()).isTrue();
        assertThat(cruzar(List.of(vale), List.of(menor, mayor, suya), DOS_NIVELES))
                .as("el mismo resultado con las partidas en otro orden y con más niveles: no baja al siguiente")
                .isEqualTo(resultados);
        assertThat(new Propuesto(2, suya, "vale-cxc-por-fecha").porImporte())
                .as("la propuesta de un nivel con confirmación no viene de una colisión")
                .isFalse();
    }

    @Test
    @DisplayName(
            "CP-021-01-6 Si ninguna candidata, o más de una, tiene el importe del vale, o la que lo tiene se repite"
                    + " en el reporte, sigue siendo colisión, con todas")
    void sinUnaSolaConSuImporte() {
        PartidaCandidata una = partida(10, "25.50", "777", "4521", "99881");
        PartidaCandidata otra = partida(11, "25.50", "777", "4521", "99881");
        PartidaCandidata menor = partida(12, "12.75", "777", "4521", "99881");
        PartidaCandidata mayor = partida(13, "30.00", "777", "4521", "99881");
        PartidaCandidata gemela = repetida(14, "25.50", "777", "4521", "99881");
        List<VoucherACruzar> vale = List.of(vale(1, "25.50", "777", "4521", "99881"));

        assertThat(cruzar(vale, List.of(una, otra, menor), UN_NIVEL))
                .containsExactly(colision(1, EXACTO, CausaDeColision.VARIAS_CANDIDATAS, 2, una, otra, menor));
        assertThat(cruzar(vale, List.of(menor, mayor), UN_NIVEL))
                .containsExactly(colision(1, EXACTO, CausaDeColision.VARIAS_CANDIDATAS, 0, menor, mayor));
        assertThat(cruzar(vale, List.of(gemela, menor), UN_NIVEL))
                .as("su gemela pudo quedar fuera del universo: el motor no la propone (DEC-006 p. 2)")
                .containsExactly(colision(1, EXACTO, CausaDeColision.REPETIDA_EN_EL_REPORTE, 1, menor, gemela));
    }

    @Test
    @DisplayName("CP-021-01-7 Si las candidatas lo son también de otro vale, colisión para los dos: el importe no"
            + " reparte cuentas por cobrar entre vales (RB-33)")
    void candidatasDeOtroVale() {
        PartidaCandidata diez = partida(10, "10.00", "777", "4521", "99881");
        PartidaCandidata veinte = partida(11, "20.00", "777", "4521", "99881");

        assertThat(cruzar(
                        List.of(vale(1, "10.00", "777", "4521", "99881"), vale(2, "20.00", "777", "4521", "99881")),
                        List.of(diez, veinte),
                        UN_NIVEL))
                .containsExactly(
                        colision(1, EXACTO, CausaDeColision.COMPARTIDA_CON_OTRO_VALE, 1, diez, veinte),
                        colision(2, EXACTO, CausaDeColision.COMPARTIDA_CON_OTRO_VALE, 1, diez, veinte));
    }

    @Test
    @DisplayName(
            "CP-021-01-8 Si una persona rechaza esa propuesta, queda la cuenta por cobrar de otro importe: diferencia"
                    + " de valor, para la bandeja (AP-264)")
    void propuestaPorImporteRechazada() {
        PartidaCandidata suya = partida(10, "25.50", "777", "4521", "99881");
        PartidaCandidata menor = partida(11, "12.75", "777", "4521", "99881");

        assertThat(CruceEnCascada.cruzar(
                        List.of(vale(1, "25.50", "777", "4521", "99881")),
                        List.of(suya, menor),
                        DOS_NIVELES,
                        Map.of(1L, Set.of("h10"))))
                .containsExactly(new DiferenciaDeValor(1, menor, Money.de("12.75"), "vale-cxc"));
    }

    @Test
    @DisplayName("CP-021-01-17 Varias líneas con las llaves del vale, ninguna con su importe, que juntas lo suman al"
            + " centavo: colisión por varias líneas, con todas, y no se concilia (AP-364)")
    void variasLineasQueSumanElImporte() {
        PartidaCandidata una = partida(10, "60.00", "777", "4521", "99881");
        PartidaCandidata otra = partida(11, "49.00", "777", "4521", "99881");

        assertThat(cruzar(
                        List.of(vale(1, "109.00", "777", "4521", "99881")),
                        List.of(otra, una),
                        List.of(EXACTO_VARIAS_LINEAS, SIN_AUTORIZACION)))
                .singleElement()
                .isEqualTo(colision(1, EXACTO_VARIAS_LINEAS, CausaDeColision.SUMAN_EL_IMPORTE, 0, una, otra));
    }

    @Test
    @DisplayName("CP-021-01-18 Si la suma de todas las líneas no es el importe del vale al centavo, ni las de una parte"
            + " de ellas: colisión por varias candidatas, sin combinaciones parciales (AP-364; RB-27)")
    void variasLineasQueNoSuman() {
        PartidaCandidata sesenta = partida(10, "60.00", "777", "4521", "99881");
        PartidaCandidata cuarentaYNueve = partida(11, "48.99", "777", "4521", "99881");
        PartidaCandidata cuarentaYNueveJustos = partida(12, "49.00", "777", "4521", "99881");
        PartidaCandidata cinco = partida(13, "5.00", "777", "4521", "99881");

        assertThat(cruzar(
                        List.of(vale(1, "109.00", "777", "4521", "99881")),
                        List.of(sesenta, cuarentaYNueve),
                        List.of(EXACTO_VARIAS_LINEAS)))
                .singleElement()
                .isEqualTo(colision(
                        1, EXACTO_VARIAS_LINEAS, CausaDeColision.VARIAS_CANDIDATAS, 0, sesenta, cuarentaYNueve));
        assertThat(cruzar(
                        List.of(vale(1, "109.00", "777", "4521", "99881")),
                        List.of(sesenta, cuarentaYNueveJustos, cinco),
                        List.of(EXACTO_VARIAS_LINEAS)))
                .as("60 + 49 + 5 no es 109, aunque 60 + 49 lo sea: el motor no elige líneas")
                .singleElement()
                .isEqualTo(colision(
                        1,
                        EXACTO_VARIAS_LINEAS,
                        CausaDeColision.VARIAS_CANDIDATAS,
                        0,
                        sesenta,
                        cuarentaYNueveJustos,
                        cinco));
    }

    @Test
    @DisplayName("CP-021-01-19 Un nivel que no lo declara no señala las varias líneas, aunque sumen el importe")
    void variasLineasSoloEnElNivelQueLoDeclara() {
        PartidaCandidata una = partida(10, "60.00", "777", "4521", "99881");
        PartidaCandidata otra = partida(11, "49.00", "777", "4521", "99881");

        assertThat(cruzar(List.of(vale(1, "109.00", "777", "4521", "99881")), List.of(una, otra), UN_NIVEL))
                .singleElement()
                .isEqualTo(colision(1, EXACTO, CausaDeColision.VARIAS_CANDIDATAS, 0, una, otra));
    }

    @Test
    @DisplayName(
            "CP-021-01-20 Si una de las líneas tiene el importe del vale, se propone esa, como hasta ahora (AP-266)")
    void variasLineasConUnaDeSuImporte() {
        PartidaCandidata suya = partida(10, "109.00", "777", "4521", "99881");
        PartidaCandidata cero = partida(11, "0.00", "777", "4521", "99881");

        assertThat(cruzar(
                        List.of(vale(1, "109.00", "777", "4521", "99881")),
                        List.of(suya, cero),
                        List.of(EXACTO_VARIAS_LINEAS)))
                .containsExactly(new Propuesto(1, suya, "vale-cxc", List.of(cero)));
    }

    @Test
    @DisplayName("CP-021-01-21 Una línea repetida en el reporte no se suma: colisión por repetida (AP-364, P4)")
    void variasLineasConUnaRepetida() {
        PartidaCandidata una = partida(10, "60.00", "777", "4521", "99881");
        PartidaCandidata repetida = repetida(11, "49.00", "777", "4521", "99881");

        assertThat(cruzar(
                        List.of(vale(1, "109.00", "777", "4521", "99881")),
                        List.of(una, repetida),
                        List.of(EXACTO_VARIAS_LINEAS)))
                .singleElement()
                .isEqualTo(colision(1, EXACTO_VARIAS_LINEAS, CausaDeColision.REPETIDA_EN_EL_REPORTE, 0, una, repetida));
    }

    @Test
    @DisplayName("CP-021-01-22 Líneas que también son candidatas de otro vale no se suman: colisión para los dos"
            + " (AP-364, P4; RB-33)")
    void variasLineasCompartidasConOtroVale() {
        PartidaCandidata una = partida(10, "60.00", "777", "4521", "99881");
        PartidaCandidata otra = partida(11, "49.00", "777", "4521", "99881");

        assertThat(cruzar(
                        List.of(vale(1, "109.00", "777", "4521", "99881"), vale(2, "109.00", "777", "4521", "99881")),
                        List.of(una, otra),
                        List.of(EXACTO_VARIAS_LINEAS)))
                .containsExactly(
                        colision(1, EXACTO_VARIAS_LINEAS, CausaDeColision.COMPARTIDA_CON_OTRO_VALE, 0, una, otra),
                        colision(2, EXACTO_VARIAS_LINEAS, CausaDeColision.COMPARTIDA_CON_OTRO_VALE, 0, una, otra));
    }

    @Test
    @DisplayName("HU-019 Sin niveles no hay cruce: es un error de configuración, no un resultado")
    void sinNiveles() {
        assertThatThrownBy(() -> cruzar(List.of(), List.of(), List.of())).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("CP-019-01-22 Con margen de fecha, concilia solo si las fechas no se separan más que él, antes o"
            + " después; fuera del margen o sin fecha lo propone, sin otras candidatas (AP-402)")
    void margenDeFecha() {
        VoucherACruzar vale = vale(1, "136.60", "1003", "93", "998811");

        assertThat(conMargen(0, vale, FECHA)).isInstanceOf(Conciliado.class);
        assertThat(conMargen(0, vale, "2026-11-18")).isEqualTo(propuestoPorFecha("2026-11-18"));
        assertThat(conMargen(0, vale, "2026-11-16")).isEqualTo(propuestoPorFecha("2026-11-16"));
        assertThat(conMargen(1, vale, "2026-11-18")).isInstanceOf(Conciliado.class);
        assertThat(conMargen(1, vale, "2026-11-16")).isInstanceOf(Conciliado.class);
        assertThat(conMargen(1, vale, "2026-11-19")).isEqualTo(propuestoPorFecha("2026-11-19"));
        assertThat(conMargen(0, vale, null)).isEqualTo(propuestoPorFecha(null));

        Propuesto propuesto = propuestoPorFecha("2026-11-18");
        assertThat(propuesto.porImporte()).isFalse();
        assertThat(propuesto.porExcepcion()).isTrue();
        assertThat(new Propuesto(1, propuesto.partida(), "vale-cxc-por-fecha").porExcepcion())
                .isFalse();
    }

    @Test
    @DisplayName("CP-019-01-23 El margen de fecha no cambia lo demás: con otro valor sigue la diferencia, con dos"
            + " candidatas sigue la propuesta por el importe y el vale propuesto no baja al nivel siguiente (AP-402)")
    void margenDeFechaConLoDemas() {
        VoucherACruzar vale = vale(1, "50.00", "1003", "93", "998811");
        PartidaCandidata otroValor = partidaDel(10, "49.97", "2026-11-18", "1003", "93", "998811");
        assertThat(cruzar(List.of(vale), List.of(otroValor), List.of(exactoConMargen(0), SIN_AUTORIZACION)))
                .containsExactly(new DiferenciaDeValor(1, otroValor, Money.de("0.03"), "vale-cxc"));

        PartidaCandidata suya = partidaDel(11, "50.00", "2026-11-18", "1003", "93", "998811");
        assertThat(cruzar(List.of(vale), List.of(otroValor, suya), List.of(exactoConMargen(0), SIN_AUTORIZACION)))
                .containsExactly(new Propuesto(1, suya, "vale-cxc", List.of(otroValor)));

        PartidaCandidata sinSuAutorizacion = partida(12, "50.00", "1003", "93", "111111");
        assertThat(cruzar(
                        List.of(vale), List.of(suya, sinSuAutorizacion), List.of(exactoConMargen(0), SIN_AUTORIZACION)))
                .containsExactly(Propuesto.porFecha(1, suya, "vale-cxc"));
    }

    /** El segundo nivel de Diners desde AP-542: concilia solo, si no hay duda. */
    private static final NivelDeCruce OTRA_AUTORIZACION = new NivelDeCruce(
            "vale-cxc-por-fecha",
            false,
            List.of("lote", "voucher", "valor_total", "fecha_vale"),
            false,
            false,
            OptionalInt.empty(),
            List.of("lote", "voucher"),
            List.of("autorizacion"));

    private static final List<NivelDeCruce> NIVELES_DE_DINERS = List.of(EXACTO, OTRA_AUTORIZACION);

    @Test
    @DisplayName("CP-019-02-14 Con otra autorización y el mismo lote, voucher, valor y fecha, el vale concilia solo y"
            + " guarda su nivel (AP-542)")
    void otraAutorizacionConcilia() {
        VoucherACruzar vale = vale(1, "50.10", "1003", "93", "700111");
        PartidaCandidata suya = partida(10, "50.10", "1003", "93", "700222");
        PartidaCandidata ajena = partida(11, "50.10", "1003", "94", "700111");

        assertThat(cruzar(List.of(vale), List.of(ajena, suya), NIVELES_DE_DINERS))
                .containsExactly(new Conciliado(1, suya, "vale-cxc-por-fecha"));
    }

    @Test
    @DisplayName("CP-019-02-10 Con otra autorización y además otro valor u otra fecha, no concilia ni se propone"
            + " (AP-542)")
    void otraAutorizacionYOtroDato() {
        VoucherACruzar vale = vale(1, "50.10", "1003", "93", "700111");

        assertThat(cruzar(List.of(vale), List.of(partida(10, "50.09", "1003", "93", "700222")), NIVELES_DE_DINERS))
                .containsExactly(new SinRegistro(1));
        assertThat(cruzar(
                        List.of(vale),
                        List.of(partidaDel(10, "50.10", "2026-11-18", "1003", "93", "700222")),
                        NIVELES_DE_DINERS))
                .containsExactly(new SinRegistro(1));
    }

    @Test
    @DisplayName("CP-019-02-11 Con otra autorización, si otra cuenta por cobrar libre tiene su lote y su voucher, la"
            + " propone a una persona; la que se le rechazó no cuenta (AP-542)")
    void otraAutorizacionConOtraParecida() {
        VoucherACruzar vale = vale(1, "50.10", "1003", "93", "700111");
        PartidaCandidata suya = partida(10, "50.10", "1003", "93", "700222");
        PartidaCandidata otroValor = partida(11, "25.00", "1003", "93", "555555");
        PartidaCandidata otraFecha = partidaDel(12, "50.10", "2026-11-18", "1003", "93", "555555");

        for (PartidaCandidata otra : List.of(otroValor, otraFecha)) {
            assertThat(cruzar(List.of(vale), List.of(suya, otra), NIVELES_DE_DINERS))
                    .containsExactly(Propuesto.porDuda(1, suya, "vale-cxc-por-fecha"));
            assertThat(CruceEnCascada.cruzar(
                            List.of(vale),
                            List.of(suya, otra),
                            NIVELES_DE_DINERS,
                            Map.of(1L, Set.of(otra.identidadHash()))))
                    .containsExactly(new Conciliado(1, suya, "vale-cxc-por-fecha"));
        }
        assertThat(Propuesto.porDuda(1, suya, "vale-cxc-por-fecha").porExcepcion())
                .as("se guarda débil: la base exige que la confirme una persona")
                .isTrue();
    }

    @Test
    @DisplayName("CP-019-02-12 La cuenta por cobrar que ya es de otro vale en el primer nivel no crea la duda (AP-542)")
    void laDeOtroValeNoCuenta() {
        VoucherACruzar exacto = vale(1, "25.00", "1003", "93", "555555");
        VoucherACruzar otraAutorizacion = vale(2, "50.10", "1003", "93", "700111");
        PartidaCandidata delExacto = partida(10, "25.00", "1003", "93", "555555");
        PartidaCandidata suya = partida(11, "50.10", "1003", "93", "700222");

        assertThat(cruzar(List.of(exacto, otraAutorizacion), List.of(delExacto, suya), NIVELES_DE_DINERS))
                .containsExactly(
                        new Conciliado(1, delExacto, "vale-cxc"), new Conciliado(2, suya, "vale-cxc-por-fecha"));
    }

    @Test
    @DisplayName("CP-019-02-13 Si el vale o la cuenta por cobrar no traen autorización, se propone a una persona"
            + " (AP-542)")
    void sinAutorizacionSePropone() {
        PartidaCandidata suya = partida(10, "50.10", "1003", "93", "700222");
        PartidaCandidata sinDato = partida(11, "50.10", "1003", "93", " ");

        assertThat(cruzar(List.of(vale(1, "50.10", "1003", "93", null)), List.of(suya), NIVELES_DE_DINERS))
                .containsExactly(Propuesto.porDuda(1, suya, "vale-cxc-por-fecha"));
        assertThat(cruzar(List.of(vale(1, "50.10", "1003", "93", "700111")), List.of(sinDato), NIVELES_DE_DINERS))
                .containsExactly(Propuesto.porDuda(1, sinDato, "vale-cxc-por-fecha"));
    }

    @Test
    @DisplayName("CP-021-01-24 Con otra autorización, dos iguales, una repetida o una de dos vales siguen en colisión"
            + " (AP-542)")
    void otraAutorizacionEnColision() {
        VoucherACruzar vale = vale(1, "50.10", "1003", "93", "700111");
        VoucherACruzar otroVale = vale(2, "50.10", "1003", "93", "111111");
        PartidaCandidata una = partida(10, "50.10", "1003", "93", "700222");
        PartidaCandidata otra = partida(11, "50.10", "1003", "93", "700333");

        assertThat(cruzar(List.of(vale), List.of(una, otra), NIVELES_DE_DINERS)).allMatch(Colision.class::isInstance);
        assertThat(cruzar(List.of(vale), List.of(repetida(10, "50.10", "1003", "93", "700222")), NIVELES_DE_DINERS))
                .allMatch(Colision.class::isInstance);
        assertThat(cruzar(List.of(vale, otroVale), List.of(una), NIVELES_DE_DINERS))
                .hasSize(2)
                .allMatch(Colision.class::isInstance);
    }

    private static NivelDeCruce exactoConMargen(int dias) {
        return new NivelDeCruce(
                "vale-cxc", false, List.of("lote", "voucher", "autorizacion"), false, true, OptionalInt.of(dias));
    }

    private static ResultadoDeCruce conMargen(int dias, VoucherACruzar vale, String fechaEnAx) {
        PartidaCandidata partida = partidaDel(10, "136.60", fechaEnAx, "1003", "93", "998811");
        return cruzar(List.of(vale), List.of(partida), List.of(exactoConMargen(dias), SIN_AUTORIZACION))
                .getFirst();
    }

    private static Propuesto propuestoPorFecha(String fechaEnAx) {
        return Propuesto.porFecha(1, partidaDel(10, "136.60", fechaEnAx, "1003", "93", "998811"), "vale-cxc");
    }
}
