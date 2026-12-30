package com.veris.conciliacion.core.parsing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import com.veris.conciliacion.core.calculation.ReglaDeRechazo;
import com.veris.conciliacion.core.canonical.Money;
import com.veris.conciliacion.core.expresiones.EvaluadorPropio;
import com.veris.conciliacion.core.expresiones.Valor;
import com.veris.conciliacion.core.pack.LayoutDelPack;
import com.veris.conciliacion.core.pack.LayoutDelPack.CampoDelLayout;
import com.veris.conciliacion.core.pack.LayoutDelPack.CuadrePorBloque;
import com.veris.conciliacion.core.pack.RolLayout;
import com.veris.conciliacion.core.parsing.ResultadoNormalizacion.LiquidacionNormalizada;
import com.veris.conciliacion.core.parsing.ResultadoNormalizacion.VoucherNormalizado;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * El parser declarativo con el layout real del pack de liquidación en Excel (HU-015 a HU-017). Los Excel los escribe
 * la prueba, con valores inventados; pendiente de validar con real.
 */
@DisplayName("Normalización con el layout del pack (HU-015, HU-016, HU-017)")
class NormalizerTest {

    private static final int FILAS_MAXIMAS = 65_536;
    private static final String LIQUIDACION = "12345678";
    private static final String OTRA_LIQUIDACION = "87654321";
    private static final int FECHA = 20261124;

    private final LayoutDelPack layout = ExcelDePrueba.layoutDeLiquidacion();
    private final CuadrePorBloque cuadre = layout.cuadre().orElseThrow();
    private final Normalizer normalizer = new Normalizer(new EvaluadorPropio());
    private final ReglaDeRechazo rechazo = ReglaDeRechazo.de(
            new EvaluadorPropio(),
            ExcelDePrueba.packDelLiquidador().condicionDeRechazo().orElseThrow(),
            ExcelDePrueba.campos().tiposDeExpresion());

    @Test
    @DisplayName("CP-015-01-1 Un Excel del liquidador queda en campos canónicos, sin edición manual")
    void camposCanonicos() {
        ResultadoNormalizacion resultado =
                normalizar(bloque(LIQUIDACION, vale("4521", "10.10"), vale("4522", "20.20")));

        assertThat(resultado.cuadra()).isTrue();
        assertThat(resultado.vouchers()).hasSize(2);
        VoucherNormalizado primero = resultado.vouchers().getFirst();
        assertThat(primero.texto("voucher")).contains("4521");
        assertThat(primero.texto("lote")).contains("777");
        assertThat(primero.texto("autorizacion")).contains("4521");
        assertThat(primero.texto("numero_liquidacion")).contains(LIQUIDACION);
        assertThat(primero.fecha("fecha_vale")).contains(LocalDate.of(2026, 11, 24));
        assertThat(primero.importe("valor_total")).contains(Money.de("10.10"));
        assertThat(primero.texto("numero_liquidacion_corto")).contains("45678");
        assertThat(primero.hashLinea()).matches("[0-9a-f]{64}");
    }

    @Test
    @DisplayName("CP-016-01-1 Ningún registro de cabecera ni de total suma en los vouchers ni en la liquidación")
    void cabeceraYTotalNoSuman() {
        ResultadoNormalizacion resultado =
                normalizar(bloque(LIQUIDACION, vale("4521", "10.10"), vale("4522", "20.20")));

        assertThat(resultado.vouchers()).extracting(VoucherNormalizado::linea).containsExactly(3, 4);
        assertThat(resultado.total("valor_total")).isEqualTo(Money.de("30.30"));
        assertThat(resultado.liquidaciones()).singleElement().satisfies(liquidacion -> {
            assertThat(liquidacion.numeroLiquidacion()).isEqualTo(LIQUIDACION);
            assertThat(liquidacion.vouchers()).isEqualTo(2);
            assertThat(liquidacion.totalBruto()).isEqualTo(Money.de("30.30"));
            // 3 % de 10.10 es 0.303 y de 20.20 es 0.606: redondeados al centavo, 0.30 y 0.61
            assertThat(liquidacion.totalComision()).isEqualTo(Money.de("0.91"));
            assertThat(liquidacion.totalNeto()).isEqualTo(Money.de("29.39"));
        });
    }

    @Test
    @DisplayName("CP-016-02-1 Vouchers más excluidos más apartados más observados es el total de registros leídos")
    void ecuacionDeRegistros() {
        List<List<Object>> filas = new ArrayList<>(bloque(LIQUIDACION, vale("4521", "10.10"), vale("4522", "20.20")));
        filas.add(ExcelDePrueba.cabecera(layout));
        filas.addAll(bloque(OTRA_LIQUIDACION, vale("4600", "5.00")));

        ResultadoNormalizacion resultado = normalizar(filas);

        assertThat(resultado.registrosLeidos()).isEqualTo(filas.size());
        assertThat(resultado.vouchers().size()
                        + resultado.totalExcluidos()
                        + resultado.apartados().size()
                        + resultado.observadas().size())
                .isEqualTo(resultado.registrosLeidos());
        // Dos cabeceras y dos totales de bloque, y la cabecera repetida
        assertThat(resultado.totalExcluidos()).isEqualTo(5);
        assertThat(resultado.liquidaciones()).hasSize(2);
    }

    @Test
    @DisplayName("AP-191 Lo que declara el banco en sus totales queda aparte, aunque una fila no llegue a voucher")
    void totalDeclarado() {
        List<List<Object>> filas = new ArrayList<>(bloque(LIQUIDACION, vale("4521", "10.10"), vale("4522", "20.20")));
        filas.addAll(bloque(OTRA_LIQUIDACION, vale("4600", "5.00")));
        filas.get(2).set(columnaDe("fecha_vale"), "no-es-fecha");

        ResultadoNormalizacion resultado = normalizar(filas);

        assertThat(resultado.vouchers()).hasSize(2);
        assertThat(resultado.observadas()).hasSize(1);
        assertThat(resultado.declarado()).hasValueSatisfying(declarado -> {
            assertThat(declarado.registrosDeDetalle()).isEqualTo(3);
            assertThat(declarado.importes())
                    .containsEntry("valor_total", Money.de("35.30"))
                    .containsKey("comision");
        });
    }

    @Test
    @DisplayName("AP-188 Del registro original salen los mismos campos que al normalizar; uno ilegible queda vacío")
    void camposDelRegistro() {
        VoucherNormalizado voucher = normalizar(bloque(LIQUIDACION, vale("4521", "10.10")))
                .vouchers()
                .getFirst();
        Map<String, String> raw = new HashMap<>(voucher.raw());

        Map<String, Valor> campos = Normalizer.camposDelRegistro(
                layout, ExcelDePrueba.campos(), raw, Set.of("valor_total", "comision", "iva"));

        assertThat(campos)
                .containsOnlyKeys("valor_total", "comision", "iva")
                .containsEntry("valor_total", voucher.campos().get("valor_total"))
                .containsEntry("comision", voucher.campos().get("comision"));
        raw.put(origenDe("comision"), "no-es-importe");
        assertThat(Normalizer.camposDelRegistro(layout, ExcelDePrueba.campos(), raw, Set.of("comision")))
                .containsEntry("comision", Valor.Nulo.VALOR);
    }

    private String origenDe(String destino) {
        return layout.campos().stream()
                .filter(campo -> destino.equals(campo.destino()))
                .findFirst()
                .orElseThrow()
                .origen();
    }

    private int columnaDe(String destino) {
        return ExcelDePrueba.cabecera(layout).indexOf(origenDe(destino));
    }

    @Test
    @DisplayName("CP-016-03-1 Si al bloque le falta un voucher, su total no cuadra y se dice cuánto difiere")
    void faltaUnVoucher() {
        List<List<Object>> filas = new ArrayList<>(bloque(LIQUIDACION, vale("4521", "10.10"), vale("4522", "20.20")));
        filas.remove(2);

        ResultadoNormalizacion resultado = normalizar(filas);

        assertThat(resultado.cuadra()).isFalse();
        assertThat(resultado.descuadres())
                .singleElement()
                .satisfies(descuadre -> assertThat(descuadre)
                        .startsWith("Bloque de las líneas 2 a 4: ")
                        .contains("en «valor total» el total es 30.30 y los vales suman 10.10 (diferencia 20.20)")
                        .contains("«comisión»")
                        .contains("«valor a pagar»")
                        .endsWith(
                                "Ningún vale del bloque tiene un error a la vista: tiene que revisarlo el liquidador"));
        assertThat(resultado.porRevisar()).isEmpty();
    }

    @Test
    @DisplayName("AP-541 En un bloque que no cuadra se señalan los vales cuyo total no es comisión más valor a pagar")
    void valesPorRevisar() {
        List<List<Object>> filas = new ArrayList<>(bloque(LIQUIDACION, vale("4521", "10.10"), vale("4522", "20.20")));
        filas.get(2).set(columnaDe("valor_total"), new BigDecimal("20.19"));
        filas.addAll(bloque(OTRA_LIQUIDACION, vale("4600", "5.00")));

        ResultadoNormalizacion resultado = normalizar(filas);

        assertThat(resultado.descuadres())
                .singleElement()
                .satisfies(descuadre ->
                        assertThat(descuadre).contains("(diferencia 0.01)").doesNotContain("Ningún vale"));
        assertThat(resultado.porRevisar()).singleElement().satisfies(vale -> {
            assertThat(vale.linea()).isEqualTo(4);
            assertThat(vale.motivo()).isEqualTo("Sus cifras no cumplen: valor total = comisión + valor a pagar");
        });
        assertThat(resultado.registrosLeidos()).isEqualTo(resultado.vouchers().size() + resultado.totalExcluidos());
    }

    @Test
    @DisplayName("AP-541 Un vale incoherente en un bloque que cuadra no se señala: va a la bandeja con su fórmula")
    void incoherenteEnUnBloqueQueCuadra() {
        Map<String, Object> incoherente = new HashMap<>(vale("4521", "10.10"));
        incoherente.put("valor_pago", new BigDecimal("1.00"));

        ResultadoNormalizacion resultado = normalizar(bloque(LIQUIDACION, incoherente));

        assertThat(resultado.cuadra()).isTrue();
        assertThat(resultado.porRevisar()).isEmpty();
    }

    @Test
    @DisplayName("AP-541 Un importe ilegible descuadra su bloque y deja su fila observada, con el nombre del campo")
    void importeIlegible() {
        List<List<Object>> filas = new ArrayList<>(bloque(LIQUIDACION, vale("4521", "10.10"), vale("4522", "20.20")));
        filas.get(1).set(columnaDe("valor_total"), "DIEZ");

        ResultadoNormalizacion resultado = normalizar(filas);

        assertThat(resultado.descuadres())
                .singleElement()
                .satisfies(descuadre -> assertThat(descuadre).doesNotContain("Ningún vale"));
        assertThat(resultado.observadas()).singleElement().satisfies(observada -> {
            assertThat(observada.linea()).isEqualTo(3);
            assertThat(observada.motivo()).startsWith("valor total: ");
        });
    }

    @Test
    @DisplayName("CP-016-04-1 Un tipo de registro desconocido se aparta y se advierte, sin sumar")
    void tipoDesconocido() {
        List<List<Object>> filas = new ArrayList<>(bloque(LIQUIDACION, vale("4521", "10.10")));
        Map<String, Object> ajuste = new HashMap<>(vale("4999", "99.99"));
        ajuste.put("tipo_registro", 4);
        filas.add(2, ExcelDePrueba.fila(layout, ajuste));

        ResultadoNormalizacion resultado = normalizar(filas);

        assertThat(resultado.apartados())
                .singleElement()
                .satisfies(apartado ->
                        assertThat(apartado.motivo()).contains("'4'").contains("CA-016-04"));
        assertThat(resultado.vouchers()).hasSize(1);
        assertThat(resultado.cuadra()).isTrue();
    }

    @Test
    @DisplayName("AP-409 Un vale rechazado por el liquidador no entra en el total de su bloque, y el bloque cuadra")
    void rechazadoFueraDelTotal() {
        List<List<Object>> filas = new ArrayList<>(bloque(LIQUIDACION, vale("4521", "10.10"), vale("4522", "20.20")));
        filas.add(2, ExcelDePrueba.fila(layout, rechazado("4999", "12.00")));

        ResultadoNormalizacion resultado = normalizar(filas);

        assertThat(resultado.descuadres()).isEmpty();
        assertThat(resultado.vouchers()).as("el rechazado sigue siendo un vale").hasSize(3);
        assertThat(resultado.declarado()).hasValueSatisfying(declarado -> {
            assertThat(declarado.registrosDeDetalle()).isEqualTo(3);
            assertThat(declarado.importes()).containsEntry("valor_total", Money.de("30.30"));
            assertThat(declarado.rechazados()).containsEntry("valor_total", Money.de("12.00"));
        });
    }

    @Test
    @DisplayName("AP-409 Un total que sí suma el vale rechazado no cuadra: el archivo se rechaza")
    void rechazadoDentroDelTotal() {
        ResultadoNormalizacion resultado =
                normalizar(bloque(LIQUIDACION, vale("4521", "10.10"), rechazado("4999", "12.00")));

        assertThat(resultado.descuadres())
                .anySatisfy(descuadre -> assertThat(descuadre)
                        .contains("en «valor total» el total es 22.10")
                        .contains("los vales, sin los rechazados por el liquidador (1), suman 10.10"));
    }

    @Test
    @DisplayName("AP-409 Con un rechazado en el bloque, cualquier otra diferencia sigue sin cuadrar")
    void rechazadoYOtraDiferencia() {
        List<List<Object>> filas = new ArrayList<>(bloque(LIQUIDACION, vale("4521", "10.10"), vale("4522", "20.20")));
        filas.set(2, ExcelDePrueba.fila(layout, rechazado("4999", "12.00")));

        assertThat(normalizar(filas).cuadra()).isFalse();
    }

    @Test
    @DisplayName("AP-409 Los registros de tipo 5 son vales, igual que los de tipo 2, y suman en su bloque")
    void tipoCinco() {
        Map<String, Object> cinco = new HashMap<>(vale("4522", "20.20"));
        cinco.put("tipo_registro", 5);

        ResultadoNormalizacion resultado = normalizar(bloque(LIQUIDACION, vale("4521", "10.10"), cinco));

        assertThat(cuadre.tiposDetalle()).containsExactly("2", "5");
        assertThat(resultado.vouchers()).hasSize(2);
        assertThat(resultado.apartados()).isEmpty();
        assertThat(resultado.descuadres()).isEmpty();
        assertThat(resultado.declarado()).hasValueSatisfying(declarado -> {
            assertThat(declarado.registrosDeDetalle()).isEqualTo(2);
            assertThat(declarado.importes()).containsEntry("valor_total", Money.de("30.30"));
            assertThat(declarado.rechazados()).isEmpty();
        });
    }

    /** Un vale que rechazó el liquidador: con su causal y sin nada que pagar. */
    private Map<String, Object> rechazado(String voucher, String total) {
        Map<String, Object> rechazado = new HashMap<>(vale(voucher, total));
        rechazado.put("numero_liquidacion", Integer.valueOf(LIQUIDACION));
        rechazado.put("causal_rechazo", 98);
        rechazado.put("valor_pago", BigDecimal.ZERO);
        return rechazado;
    }

    @Test
    @DisplayName("CP-017-02-1 Una llave de dígitos pierde los ceros a la izquierda y conserva el valor original")
    void cerosALaIzquierda() {
        Map<String, Object> vale = new HashMap<>(vale("4521", "10.10"));
        vale.put("voucher", "004521");

        ResultadoNormalizacion resultado = normalizar(bloque(LIQUIDACION, vale));

        VoucherNormalizado voucher = resultado.vouchers().getFirst();
        assertThat(voucher.texto("voucher")).contains("4521");
        assertThat(voucher.valoresOriginales()).containsEntry("voucher", "004521");
        assertThat(voucher.raw()).containsValue("004521");
    }

    @Test
    @DisplayName(
            "CP-017-03-1 Un valor que no se puede transformar deja la fila observada con su motivo, sin su contenido")
    void valorQueNoSeTransforma() {
        Map<String, Object> fechaMala = new HashMap<>(vale("4521", "10.10"));
        fechaMala.put("fecha_vale", 20261340);
        Map<String, Object> tresDecimales = new HashMap<>(vale("4522", "0.00"));
        tresDecimales.put("valor_total", new BigDecimal("20.205"));

        ResultadoNormalizacion resultado = normalizar(List.of(
                inicio(LIQUIDACION),
                ExcelDePrueba.fila(layout, fechaMala),
                ExcelDePrueba.fila(layout, tresDecimales),
                total(LIQUIDACION, "30.31", "0.30", "0.00")));

        assertThat(resultado.vouchers()).isEmpty();
        assertThat(resultado.observadas()).hasSize(2);
        assertThat(resultado.observadas().get(0).motivo())
                .contains("fecha del vale")
                .contains("20261340");
        assertThat(resultado.observadas().get(1).motivo())
                .contains("valor total")
                .contains("2 decimales");
    }

    @Test
    @DisplayName("CP-015-02-7 La marca sale del nombre del archivo cuando el archivo no la trae por fila")
    void marcaPorArchivo() {
        LayoutDelPack.MarcaPorArchivo regla = layout.archivo().marcaPorArchivo().getFirst();

        ResultadoNormalizacion conMarca = normalizar(regla.patronNombre(), bloque(LIQUIDACION, vale("4521", "10.10")));
        ResultadoNormalizacion sinMarca = normalizar("OTRO.XLS", bloque(LIQUIDACION, vale("4521", "10.10")));

        assertThat(conMarca.vouchers().getFirst().texto("marca")).contains(regla.marca());
        assertThat(conMarca.liquidaciones().getFirst().marca()).contains(regla.marca());
        assertThat(sinMarca.vouchers().getFirst().texto("marca")).isEmpty();
        assertThat(sinMarca.liquidaciones().getFirst().marca()).isEqualTo(Optional.empty());
    }

    @Test
    @DisplayName("AP-188 La columna con datos personales no entra en el registro original ni en su huella")
    void datoPersonalFueraDeRaw() {
        String personal = layout.campos().stream()
                .filter(LayoutDelPack.CampoDelLayout::datoPersonal)
                .findFirst()
                .orElseThrow()
                .origen();
        List<List<Object>> conTexto = bloque(LIQUIDACION, vale("4521", "10.10"));
        List<List<Object>> otroTexto = bloque(LIQUIDACION, vale("4521", "10.10"));
        int columna = ExcelDePrueba.cabecera(layout).indexOf(personal);
        conTexto.get(1).set(columna, "TEXTO SINTETICO UNO");
        otroTexto.get(1).set(columna, "TEXTO SINTETICO DOS");

        VoucherNormalizado uno = normalizar(conTexto).vouchers().getFirst();
        VoucherNormalizado dos = normalizar(otroTexto).vouchers().getFirst();

        assertThat(uno.raw()).doesNotContainKey(personal).doesNotContainValue("TEXTO SINTETICO UNO");
        assertThat(uno.hashLinea()).isEqualTo(dos.hashLinea());
    }

    @Test
    @DisplayName("CP-015-03-1 Un archivo sin una columna del layout, o con una de más, se rechaza diciendo cuál")
    void estructuraDistinta() {
        List<Object> sinUna = ExcelDePrueba.cabecera(layout);
        String quitada = sinUna.remove(1).toString();
        List<Object> conOtra = ExcelDePrueba.cabecera(layout);
        conOtra.add("COLUMNA_NUEVA");

        assertThatThrownBy(() -> normalizarConCabecera(sinUna))
                .isInstanceOf(LecturaNoValida.class)
                .hasMessageContaining("faltan [" + quitada + "]");
        assertThatThrownBy(() -> normalizarConCabecera(conOtra))
                .isInstanceOf(LecturaNoValida.class)
                .hasMessageContaining("sobran [COLUMNA_NUEVA]");
    }

    @Test
    @DisplayName("CP-015-03-2 Una fila con datos más allá de la cabecera queda observada, con su columna, y su bloque"
            + " sigue cuadrando")
    void datosFueraDeLaCabecera() {
        List<List<Object>> filas = bloque(LIQUIDACION, vale("4521", "10.10"), vale("4522", "20.20"));
        List<Object> conUnDatoDeMas = new ArrayList<>(filas.get(1));
        conUnDatoDeMas.add("DATO SIN COLUMNA");
        filas.set(1, conUnDatoDeMas);
        List<Object> conUnaCeldaVacia = new ArrayList<>(filas.get(2));
        conUnaCeldaVacia.add("");
        filas.set(2, conUnaCeldaVacia);
        int columnas = ExcelDePrueba.cabecera(layout).size();

        ResultadoNormalizacion resultado = normalizar(filas);

        assertThat(resultado.cuadra())
                .as("el vale observado sigue sumando en su bloque: el archivo no se rechaza")
                .isTrue();
        assertThat(resultado.vouchers())
                .as("una celda vacía de más no es un dato")
                .extracting(VoucherNormalizado::linea)
                .containsExactly(4);
        assertThat(resultado.observadas()).singleElement().satisfies(observada -> {
            assertThat(observada.linea()).isEqualTo(3);
            assertThat(observada.motivo())
                    .isEqualTo("Hay datos en la columna " + (columnas + 1) + ", que no tiene título en la cabecera");
        });
    }

    @Test
    @DisplayName(
            "CP-015-03-3 Un dato bajo una columna sin título, en medio de la cabecera, también deja la fila observada")
    void datosBajoUnaColumnaSinTitulo() {
        List<Object> cabecera = ExcelDePrueba.cabecera(layout);
        cabecera.add("");
        cabecera.add("");
        List<List<Object>> filas = bloque(LIQUIDACION, vale("4521", "10.10"));
        List<Object> conDato = new ArrayList<>(filas.get(1));
        conDato.add("DATO SIN COLUMNA");
        filas.set(1, conDato);
        List<List<Object>> todas = new ArrayList<>();
        todas.add(cabecera);
        todas.addAll(filas);

        ResultadoNormalizacion resultado = normalizarFilas("ARCHIVO.XLS", todas);

        assertThat(resultado.vouchers()).isEmpty();
        assertThat(resultado.observadas())
                .singleElement()
                .satisfies(observada -> assertThat(observada.motivo()).contains("no tiene título en la cabecera"));
    }

    @Test
    @DisplayName("RNF-040 Los importes se suman exactos, al centavo: 0.10 + 0.20 es 0.30")
    void sumasExactas() {
        ResultadoNormalizacion resultado = normalizar(bloque(LIQUIDACION, vale("4521", "0.10"), vale("4522", "0.20")));

        LiquidacionNormalizada liquidacion = resultado.liquidaciones().getFirst();
        assertThat(resultado.cuadra()).isTrue();
        assertThat(liquidacion.totalBruto()).isEqualTo(Money.de("0.30"));
        assertThat(liquidacion.totalBruto().valor().scale()).isEqualTo(2);
    }

    @Nested
    @DisplayName("AP-285 La fecha de pago del registro de inicio del bloque")
    class FechaDePago {

        private static final int FECHA_DE_PAGO = 20261126;
        private static final int LINEA_DEL_INICIO = 2;

        @Test
        @DisplayName("AP-285-1 La liquidación toma la fecha de pago de su registro de inicio; el vale, la suya")
        void delRegistroDeInicio() {
            ResultadoNormalizacion resultado = normalizar(conPago(FECHA_DE_PAGO, vale("4521", "10.10")));

            assertThat(resultado.liquidaciones())
                    .singleElement()
                    .extracting(LiquidacionNormalizada::fechaPago)
                    .isEqualTo(Optional.of(LocalDate.of(2026, 11, 26)));
            assertThat(resultado.vouchers().getFirst().fecha("fecha_vale")).contains(LocalDate.of(2026, 11, 24));
            assertThat(resultado.avisos()).isEmpty();
        }

        @ParameterizedTest(name = "AP-285-2 Sin fecha de pago en el registro de inicio: «{0}»")
        @ValueSource(strings = {"", "0"})
        void sinFecha(String valor) {
            Object fecha = valor.isEmpty() ? "" : Integer.valueOf(valor);

            ResultadoNormalizacion resultado = normalizar(conPago(fecha, vale("4521", "10.10")));

            assertThat(resultado.liquidaciones())
                    .singleElement()
                    .satisfies(
                            liquidacion -> assertThat(liquidacion.fechaPago()).isEmpty());
            assertThat(resultado.avisos()).isEmpty();
            assertThat(resultado.observadas()).isEmpty();
        }

        @Test
        @DisplayName(
                "AP-285-3 Una fecha de pago que no es una fecha deja la liquidación sin ella y avisa, sin observar")
        void noEsFecha() {
            List<List<Object>> filas = conPago(20261340, vale("4521", "10.10"));

            ResultadoNormalizacion resultado = normalizar(filas);

            assertThat(resultado.liquidaciones())
                    .singleElement()
                    .satisfies(
                            liquidacion -> assertThat(liquidacion.fechaPago()).isEmpty());
            assertThat(resultado.avisos()).singleElement().satisfies(aviso -> {
                assertThat(aviso.linea()).isEqualTo(LINEA_DEL_INICIO);
                assertThat(aviso.motivo()).contains("fecha de pago").doesNotContain("20261340");
            });
            assertThat(resultado.observadas()).isEmpty();
            assertThat(resultado.vouchers()).hasSize(1);
            assertThat(resultado.vouchers().size() + resultado.totalExcluidos()).isEqualTo(resultado.registrosLeidos());
        }

        @Test
        @DisplayName("AP-285-4 Dos bloques de la misma liquidación con la misma fecha de pago la conservan")
        void mismaFechaEnDosBloques() {
            List<List<Object>> filas = new ArrayList<>(conPago(FECHA_DE_PAGO, vale("4521", "10.10")));
            filas.addAll(conPago(FECHA_DE_PAGO, vale("4522", "20.20")));

            ResultadoNormalizacion resultado = normalizar(filas);

            assertThat(resultado.liquidaciones()).singleElement().satisfies(liquidacion -> {
                assertThat(liquidacion.vouchers()).isEqualTo(2);
                assertThat(liquidacion.fechaPago()).contains(LocalDate.of(2026, 11, 26));
            });
            assertThat(resultado.avisos()).isEmpty();
        }

        @Test
        @DisplayName("AP-285-5 Dos bloques de la misma liquidación con fechas de pago distintas la dejan sin ninguna")
        void fechasDistintas() {
            List<List<Object>> filas = new ArrayList<>(conPago(FECHA_DE_PAGO, vale("4521", "10.10")));
            filas.addAll(conPago(20261127, vale("4522", "20.20")));
            filas.addAll(conPago(20261127, vale("4523", "30.30")));

            ResultadoNormalizacion resultado = normalizar(filas);

            assertThat(resultado.liquidaciones())
                    .singleElement()
                    .satisfies(
                            liquidacion -> assertThat(liquidacion.fechaPago()).isEmpty());
            // Un solo aviso por liquidación, en el primer bloque que la contradice
            assertThat(resultado.avisos())
                    .singleElement()
                    .extracting(ResultadoNormalizacion.Anotacion::linea)
                    .isEqualTo(5);
        }

        @Test
        @DisplayName("AP-285-6 Cada liquidación toma la fecha de pago de su propio bloque")
        void porLiquidacion() {
            List<List<Object>> filas = new ArrayList<>(conPago(FECHA_DE_PAGO, vale("4521", "10.10")));
            filas.addAll(bloque(OTRA_LIQUIDACION, vale("4600", "5.00")));

            ResultadoNormalizacion resultado = normalizar(filas);

            assertThat(resultado.liquidaciones())
                    .extracting(LiquidacionNormalizada::numeroLiquidacion, LiquidacionNormalizada::fechaPago)
                    .containsExactlyInAnyOrder(
                            tuple(LIQUIDACION, Optional.of(LocalDate.of(2026, 11, 26))),
                            tuple(OTRA_LIQUIDACION, Optional.empty()));
        }

        /** Un bloque de {@link #LIQUIDACION} con esta fecha de pago en la columna de su registro de inicio. */
        @SafeVarargs
        private List<List<Object>> conPago(Object fechaDePago, Map<String, Object>... vales) {
            List<List<Object>> filas = bloque(LIQUIDACION, vales);
            filas.getFirst().set(columnaDe(cuadre.campoFechaPago().orElseThrow()), fechaDePago);
            return filas;
        }
    }

    private ResultadoNormalizacion normalizar(List<List<Object>> filas) {
        return normalizar("ARCHIVO.XLS", filas);
    }

    private ResultadoNormalizacion normalizar(String nombre, List<List<Object>> filas) {
        List<List<Object>> todas = new ArrayList<>();
        todas.add(ExcelDePrueba.cabecera(layout));
        todas.addAll(filas);
        return normalizarFilas(nombre, todas);
    }

    private ResultadoNormalizacion normalizarConCabecera(List<Object> cabecera) {
        List<List<Object>> todas = new ArrayList<>();
        todas.add(cabecera);
        todas.addAll(bloque(LIQUIDACION, vale("4521", "10.10")));
        return normalizarFilas("ARCHIVO.XLS", todas);
    }

    private ResultadoNormalizacion normalizarFilas(String nombre, List<List<Object>> filas) {
        HojaLeida hoja =
                LectorXls.leer(new ByteArrayInputStream(ExcelDePrueba.libro(filas)), layout.archivo(), FILAS_MAXIMAS);
        return normalizer.normalizar(new Normalizer.Entrada(
                layout,
                ExcelDePrueba.campos(),
                ExcelDePrueba.packDelLiquidador().llavesDeCruce(),
                Map.of(),
                nombre,
                hoja,
                rechazo,
                ExcelDePrueba.packDelLiquidador().formulasAVerificar()));
    }

    /** Un bloque completo: inicio, los vales y su total con la suma exacta. */
    @SafeVarargs
    private List<List<Object>> bloque(String liquidacion, Map<String, Object>... vales) {
        List<List<Object>> filas = new ArrayList<>();
        filas.add(inicio(liquidacion));
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal comision = BigDecimal.ZERO;
        BigDecimal pago = BigDecimal.ZERO;
        for (Map<String, Object> vale : vales) {
            Map<String, Object> conLiquidacion = new HashMap<>(vale);
            conLiquidacion.put("numero_liquidacion", Integer.valueOf(liquidacion));
            filas.add(ExcelDePrueba.fila(layout, conLiquidacion));
            total = total.add((BigDecimal) vale.get("valor_total"));
            comision = comision.add((BigDecimal) vale.get("comision"));
            pago = pago.add((BigDecimal) vale.get("valor_pago"));
        }
        filas.add(total(liquidacion, total.toPlainString(), comision.toPlainString(), pago.toPlainString()));
        return filas;
    }

    private List<Object> inicio(String liquidacion) {
        return ExcelDePrueba.fila(
                layout,
                Map.of(
                        "tipo_registro", Integer.valueOf(cuadre.tipoInicio()),
                        "numero_liquidacion", Integer.valueOf(liquidacion)));
    }

    private List<Object> total(String liquidacion, String total, String comision, String pago) {
        return ExcelDePrueba.fila(
                layout,
                Map.of(
                        "tipo_registro", Integer.valueOf(cuadre.tipoTotal()),
                        "numero_liquidacion", Integer.valueOf(liquidacion),
                        "valor_total", new BigDecimal(total),
                        "comision", new BigDecimal(comision),
                        "valor_pago", new BigDecimal(pago)));
    }

    /** Un vale con una comisión del 3 % redondeada al centavo, inventada: el total es comisión más pago. */
    private Map<String, Object> vale(String voucher, String total) {
        BigDecimal valor = new BigDecimal(total);
        BigDecimal comision = valor.multiply(new BigDecimal("0.03")).setScale(2, RoundingMode.HALF_UP);
        return Map.of(
                "tipo_registro",
                Integer.valueOf(cuadre.tiposDetalle().getFirst()),
                "voucher",
                Integer.valueOf(voucher),
                "lote",
                777,
                "autorizacion",
                Integer.valueOf(voucher),
                "fecha_vale",
                FECHA,
                "valor_total",
                valor,
                "comision",
                comision,
                "valor_pago",
                valor.subtract(comision),
                "iva",
                BigDecimal.ZERO,
                "retencion_renta",
                BigDecimal.ZERO);
    }

    /**
     * El reporte de cuentas por cobrar abiertas de BC con el layout del pack común (HU-011 a HU-013), leído con sus
     * nombres de columna provisionales (AP-188, decisión 2). Valores inventados; pendiente de validar con real.
     */
    @Nested
    @DisplayName("Reporte de BC con el layout del pack común (HU-011, HU-012, HU-013)")
    class ReporteDeBc {

        private static final String PERFIL_DE_TARJETA = "TARJETAS SINTETICO";

        /** Las columnas que el layout ignora comparten el destino {@code ignorar}: un valor por ese destino las llena. */
        private static final String IGNORADAS = "ignorar";

        /** La única columna opcional del reporte: repite la autorización y el cruce no la usa (AP-412). */
        private static final String AUTORIZACION_REPETIDA = "Num. Autorización3";

        private final LayoutDelPack reporte = ExcelDePrueba.layoutDelReporte();

        @Test
        @DisplayName("CP-011-01-1 Cada partida queda en campos canónicos, con las llaves sin ceros a la izquierda")
        void partidasEnCamposCanonicos() {
            ResultadoNormalizacion resultado = leer(List.of(partida(Map.of())), parametrosDelPack());

            assertThat(resultado.observadas()).isEmpty();
            VoucherNormalizado partida = resultado.vouchers().getFirst();
            assertThat(partida.texto("lote")).contains("777");
            assertThat(partida.texto("voucher")).contains("4521");
            assertThat(partida.texto("autorizacion")).contains("99881");
            assertThat(partida.valoresOriginales()).containsEntry("lote", "000777");
            assertThat(partida.importe("valor_total")).contains(Money.de("125.50"));
            assertThat(partida.fecha("fecha_registro")).contains(LocalDate.of(2026, 11, 24));
            assertThat(partida.raw()).containsKeys("Importe para liquidar", "Num. Lote");
        }

        @Test
        @DisplayName(
                "CP-011-01-3 Los textos de la transacción y «Aprobado por» no se guardan en el registro original (PM-08)")
        void sinDatosPersonalesEnElOriginal() {
            ResultadoNormalizacion resultado =
                    leer(List.of(partida(Map.of(IGNORADAS, "TEXTO SINTETICO"))), parametrosDelPack());

            VoucherNormalizado partida = resultado.vouchers().getFirst();
            assertThat(partida.raw())
                    .as("las columnas ignoradas sin datos personales siguen en el original, como la marca de caja")
                    .containsEntry("Marca Tarjeta", "TEXTO SINTETICO")
                    .doesNotContainKeys("Texto de la transacción", "Texto de la transacción2", "Aprobado por");
            assertThat(partida.texto("marca"))
                    .as("la marca de caja no es llave (DIN-19)")
                    .isEmpty();
        }

        @Test
        @DisplayName("CP-013-01-1 Las partidas de perfil \"clientes generales\" no entran, y se cuentan (CP-013-02-1)")
        void perfilExcluido() {
            ResultadoNormalizacion resultado = leer(
                    List.of(partida(Map.of()), partida(Map.of("perfil", "clientes generales"))), parametrosDelPack());

            assertThat(resultado.vouchers()).hasSize(1);
            assertThat(resultado.excluidos()).containsEntry("perfiles-excluidos", 1);
            assertThat(resultado.totalExcluidos()).isEqualTo(1);
        }

        @Test
        @DisplayName("CP-012-01-1 Una partida sin un campo obligatorio queda observada con el campo que falta")
        void campoObligatorioVacio() {
            ResultadoNormalizacion resultado = leer(List.of(partida(Map.of("lote", ""))), parametrosDelPack());

            assertThat(resultado.vouchers()).isEmpty();
            assertThat(resultado.observadas()).singleElement().satisfies(anotacion -> {
                assertThat(anotacion.linea()).isEqualTo(2);
                assertThat(anotacion.motivo()).contains("lote es obligatorio");
            });
        }

        @Test
        @DisplayName("CP-012-03-1 Una partida de tarjeta sin perfil contable queda observada y no se usa")
        void sinPerfil() {
            ResultadoNormalizacion resultado = leer(List.of(partida(Map.of("perfil", ""))), parametrosDelPack());

            assertThat(resultado.vouchers()).isEmpty();
            assertThat(resultado.observadas())
                    .singleElement()
                    .satisfies(anotacion -> assertThat(anotacion.motivo()).contains("perfil es obligatorio"));
        }

        @Test
        @DisplayName("CP-011-02-1 Un importe con 3 decimales deja la partida observada")
        void importeNoAdmitido() {
            ResultadoNormalizacion resultado =
                    leer(List.of(partida(Map.of("valor_total", "125.505"))), parametrosDelPack());

            assertThat(resultado.vouchers()).isEmpty();
            assertThat(resultado.observadas())
                    .singleElement()
                    .satisfies(anotacion -> assertThat(anotacion.motivo()).contains("valor total"));
        }

        @Test
        @DisplayName("CP-011-02-2 Un valor que no es canónico en un campo enum deja la partida observada")
        void enumNoAdmitido() {
            LayoutDelPack conMarca = conMarcaDeCaja();
            List<List<Object>> filas = List.of(
                    ExcelDePrueba.cabecera(conMarca),
                    ExcelDePrueba.fila(conMarca, valores(Map.of("marca", "DINERS CLUB"))));

            ResultadoNormalizacion resultado = normalizarReporte(conMarca, filas, parametrosDelPack());

            assertThat(resultado.vouchers()).isEmpty();
            assertThat(resultado.observadas())
                    .singleElement()
                    .satisfies(anotacion ->
                            assertThat(anotacion.motivo()).contains("marca").contains("no es un valor admitido"));
        }

        @Test
        @DisplayName(
                "AP-190 Sin el parámetro de perfiles excluidos, el filtro no se puede evaluar y la partida no entra")
        void sinParametro() {
            ResultadoNormalizacion resultado = leer(List.of(partida(Map.of())), Map.of());

            assertThat(resultado.vouchers()).isEmpty();
            assertThat(resultado.observadas())
                    .singleElement()
                    .satisfies(anotacion -> assertThat(anotacion.motivo()).contains("perfiles_excluidos"));
        }

        @Test
        @DisplayName("CA-015-03 Un reporte con otra cabecera no se lee")
        void otraCabecera() {
            List<Object> cabecera = ExcelDePrueba.cabecera(reporte);
            cabecera.set(cabecera.indexOf("Importe para liquidar"), "importe");
            List<List<Object>> filas = List.of(cabecera, partida(Map.of()));

            assertThatThrownBy(() -> normalizarReporte(reporte, filas, parametrosDelPack()))
                    .isInstanceOf(LecturaNoValida.class)
                    .hasMessageContaining("Importe para liquidar");
        }

        @Test
        @DisplayName("AP-412 Un reporte sin «Num. Autorización3», que se ignora, se lee igual que con ella")
        void sinColumnaOpcional() {
            int posicion = ExcelDePrueba.cabecera(reporte).indexOf(AUTORIZACION_REPETIDA);
            List<List<Object>> filas = new ArrayList<>();
            for (List<Object> fila : List.of(ExcelDePrueba.cabecera(reporte), partida(Map.of()))) {
                List<Object> sinLaColumna = new ArrayList<>(fila);
                sinLaColumna.remove(posicion);
                filas.add(sinLaColumna);
            }

            ResultadoNormalizacion sin = normalizarReporte(reporte, filas, parametrosDelPack());
            ResultadoNormalizacion con = leer(List.of(partida(Map.of())), parametrosDelPack());

            assertThat(sin.observadas()).isEmpty();
            assertThat(sin.vouchers()).singleElement().satisfies(partida -> {
                VoucherNormalizado igual = con.vouchers().getFirst();
                assertThat(partida.campos()).isEqualTo(igual.campos());
                assertThat(partida.raw()).doesNotContainKey(AUTORIZACION_REPETIDA);
            });
            assertThat(con.vouchers().getFirst().raw()).containsKey(AUTORIZACION_REPETIDA);
        }

        @Test
        @DisplayName("AP-412 Una columna que no es opcional sigue haciendo falta, aunque falte también la opcional")
        void sinColumnaObligatoria() {
            List<Object> cabecera = new ArrayList<>(ExcelDePrueba.cabecera(reporte));
            cabecera.remove(AUTORIZACION_REPETIDA);
            cabecera.remove("Marca Tarjeta");
            List<List<Object>> filas = List.of(cabecera);

            assertThatThrownBy(() -> normalizarReporte(reporte, filas, parametrosDelPack()))
                    .isInstanceOf(LecturaNoValida.class)
                    .hasMessageContaining("faltan [Marca Tarjeta]");
        }

        private ResultadoNormalizacion leer(List<List<Object>> partidas, Map<String, Valor> parametros) {
            List<List<Object>> filas = new ArrayList<>();
            filas.add(ExcelDePrueba.cabecera(reporte));
            filas.addAll(partidas);
            return normalizarReporte(reporte, filas, parametros);
        }

        private ResultadoNormalizacion normalizarReporte(
                LayoutDelPack layout, List<List<Object>> filas, Map<String, Valor> parametros) {
            HojaLeida hoja = LectorXls.leer(
                    new ByteArrayInputStream(ExcelDePrueba.libro(filas)), layout.archivo(), FILAS_MAXIMAS);
            return normalizer.normalizar(new Normalizer.Entrada(
                    layout,
                    ExcelDePrueba.campos(),
                    List.of("lote", "voucher", "autorizacion"),
                    parametros,
                    "reporte-sintetico.xls",
                    hoja,
                    ReglaDeRechazo.NINGUNO,
                    List.of()));
        }

        private static Map<String, Valor> parametrosDelPack() {
            return ExcelDePrueba.packs().comun().orElseThrow().parametros();
        }

        /**
         * El reporte con «Marca Tarjeta» leída como marca: el reporte real la ignora, pero el lector sigue validando los
         * campos enum con su campo canónico.
         */
        private LayoutDelPack conMarcaDeCaja() {
            List<CampoDelLayout> campos = reporte.campos().stream()
                    .map(campo -> "Marca Tarjeta".equals(campo.origen())
                            ? new CampoDelLayout(campo.origen(), "marca", "enum")
                            : campo)
                    .toList();
            return new LayoutDelPack(
                    reporte.ruta(),
                    reporte.id(),
                    reporte.rol(),
                    reporte.patronNombre(),
                    reporte.deshabilitados(),
                    campos,
                    reporte.archivo(),
                    reporte.filtros(),
                    reporte.derivados(),
                    reporte.cuadre());
        }

        /** Una partida inventada, con estos cambios por campo canónico. */
        private List<Object> partida(Map<String, Object> cambios) {
            return ExcelDePrueba.fila(reporte, valores(cambios));
        }

        /** Los valores de una partida inventada por campo canónico, con estos cambios. */
        private static Map<String, Object> valores(Map<String, Object> cambios) {
            Map<String, Object> valores = new HashMap<>(Map.ofEntries(
                    Map.entry("lote", "000777"),
                    Map.entry("voucher", "4521"),
                    Map.entry("asiento", "AS-SINT-1"),
                    Map.entry("perfil", PERFIL_DE_TARJETA),
                    Map.entry("moneda", "USD"),
                    Map.entry("valor_total", new BigDecimal("125.50")),
                    Map.entry("fecha_registro", "2026-11-24"),
                    Map.entry("departamento", "DEP-SINT-01"),
                    Map.entry("autorizacion", "099881"),
                    Map.entry("cuenta_liquidador_ruc", "RUC-SINT-01"),
                    Map.entry("forma_pago", "TARJETA")));
            valores.putAll(cambios);
            return valores;
        }
    }

    /**
     * El estado de cuenta del banco receptor con el layout del pack común (AP-226, AP-278): la llave débil sale del
     * concepto con las transformaciones del layout. Valores inventados; el layout se validó con el real en el paso C (AP-267).
     */
    @Nested
    @DisplayName("Estado de cuenta con el layout del pack común (HU-041)")
    class EstadoDeCuenta {

        private static final List<Object> CABECERA =
                List.of("Fecha", "Codigo", "Concepto", "Tipo", "Documento", "Oficina", "Monto", "Saldo");

        private final LayoutDelPack estado = ExcelDePrueba.packs().comun().orElseThrow().layouts().stream()
                .filter(layout -> layout.rol() == RolLayout.ESTADO_CUENTA)
                .findFirst()
                .orElseThrow();

        @Test
        @DisplayName("CP-041-01-1 Cada movimiento queda en campos canónicos y del concepto salen los 5 últimos dígitos"
                + " de la liquidación (DIN-11)")
        void movimientos() {
            ResultadoNormalizacion resultado = leer(List.of(
                    movimiento("00000001-DINERS SINTETICO-N2-12345687170", "C", "2065.12"),
                    movimiento("00000001-DINERS SINTETICO-DD-12345600042", "D", "3.50")));

            assertThat(resultado.observadas()).isEmpty();
            VoucherNormalizado credito = resultado.vouchers().getFirst();
            assertThat(credito.fecha("fecha_acreditacion")).contains(LocalDate.of(2026, 5, 4));
            assertThat(credito.texto("numero_liquidacion_corto")).contains("87170");
            assertThat(credito.texto("concepto")).contains("00000001-DINERS SINTETICO-N2-12345687170");
            assertThat(credito.texto("tipo_movimiento")).contains("C");
            assertThat(credito.texto("referencia_bancaria")).contains("DOC-SINT-1");
            assertThat(credito.importe("monto_movimiento")).contains(Money.de("2065.12"));
            VoucherNormalizado debito = resultado.vouchers().get(1);
            assertThat(debito.texto("tipo_movimiento")).contains("D");
            assertThat(debito.texto("numero_liquidacion_corto")).contains("00042");
        }

        @Test
        @DisplayName("CP-041-01-3 Solo entran los movimientos de Diners: una transferencia, un depósito o una comisión"
                + " se excluyen y se cuentan, aunque compartan el código de los créditos (PM-01)")
        void soloMovimientosDelLiquidador() {
            ResultadoNormalizacion resultado = leer(List.of(
                    movimiento("00000001-DINERS SINTETICO-N2-12345687170", "C", "2065.12"),
                    movimiento("TRANSFERENCIA INTERNET", "C", "10.12"),
                    movimiento("DEP CNB 0999999999001", "C", "26.24"),
                    movimiento("COMISION SINTETICA SIN NUMERO", "D", "3.50")));

            assertThat(resultado.observadas()).isEmpty();
            assertThat(resultado.vouchers())
                    .singleElement()
                    .satisfies(credito -> assertThat(credito.texto("numero_liquidacion_corto"))
                            .contains("87170"));
            assertThat(resultado.excluidos()).containsEntry("no-es-del-liquidador", 3);
        }

        private ResultadoNormalizacion leer(List<List<Object>> movimientos) {
            List<List<Object>> filas = new ArrayList<>();
            filas.add(CABECERA);
            filas.addAll(movimientos);
            HojaLeida hoja = LectorXls.leer(
                    new ByteArrayInputStream(ExcelDePrueba.libro(filas)), estado.archivo(), FILAS_MAXIMAS);
            return normalizer.normalizar(new Normalizer.Entrada(
                    estado,
                    ExcelDePrueba.campos(),
                    List.of(),
                    Map.of(),
                    "estado-sintetico.xlsx",
                    hoja,
                    ReglaDeRechazo.NINGUNO,
                    List.of()));
        }

        /** Un movimiento con todas sus celdas de texto, como en el estado de cuenta real (AP-260). */
        private static List<Object> movimiento(String concepto, String tipo, String monto) {
            return List.of("04/05/2026", "001045", concepto, tipo, "DOC-SINT-1", "AGENCIA SINTETICA", monto, "0.00");
        }
    }
}
