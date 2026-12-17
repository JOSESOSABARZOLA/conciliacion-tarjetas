package com.veris.conciliacion.batch.aplicacion.estadocuenta;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
import static org.assertj.core.api.Assertions.tuple;

import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.LineaDeLiquidacion;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.MovimientosDelLibro;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.Resultado;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.Resumen;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.Semaforo;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.Totales;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.Vista;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.LibroDeCuadreService.Vale;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService.MovimientoBancario;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService.SumasDeLiquidacion;
import com.veris.conciliacion.batch.excel.Diseno;
import com.veris.conciliacion.batch.excel.Diseno.Celda;
import com.veris.conciliacion.batch.excel.Diseno.Tono;
import com.veris.conciliacion.batch.excel.LibroDeSalida.ColorDeColumna;
import com.veris.conciliacion.batch.excel.LibroDeSalida.Hoja;
import com.veris.conciliacion.batch.persistencia.estadocuenta.LibroDeCuadreRepository.ValeDelLibro;
import com.veris.conciliacion.core.canonical.Money;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Libro de cuadre: tabla dinámica y estado de cuenta (CA-041-01; AP-286, AP-291, AP-296)")
class LibroDeCuadreServiceTest {

    private static final LocalDate FECHA = LocalDate.of(2026, 11, 10);
    /** Comisión 10.00, valor a pagar 240.00 y retenciones 1.00 y 2.00: depósito esperado 237.00. */
    private static final SumasDeLiquidacion SUMAS =
            new SumasDeLiquidacion(2, Money.de("10.00"), Money.de("240.00"), Money.de("1.00"), Money.de("2.00"));

    /** Columnas de la hoja del estado de cuenta (AP-291). */
    private static final int MONTO = 4;

    private static final int CRUZA = 6;
    private static final int LIQUIDACION = 7;
    private static final int SUMA_DE_BANCO = 8;
    private static final int OBSERVACIONES = 13;

    @Test
    @DisplayName("CP-041-01-11 La tabla dinámica lleva por liquidación sus sumas, con los nombres de la analista y en"
            + " celeste, y una fila de totales; son las mismas con el crédito aceptado, rechazado o sin estado de cuenta"
            + " (AP-399)")
    void tablaDinamica() {
        Vista vista = vista(
                List.of(
                        linea(1, "000011111", credito(10, "11111", "237.00"), Resultado.POR_CRUZAR),
                        linea(2, "000022222", credito(11, "22222", "237.00"), Resultado.RECHAZADA),
                        sinCredito(3, "000033333")),
                List.of());

        Hoja hoja = LibroDeCuadreService.tablaDinamica(columnas(), vista, true);

        assertThat(hoja.encabezados())
                .containsExactly(
                        "Liquidación",
                        "Liquidación (5 dígitos)",
                        "Suma de Total Vale (comision + valor_pago)",
                        "Comisión (comision)",
                        "Total Neto Vale (valor_pago)",
                        "Ret Iva (iva)",
                        "Ret IRF (retencion_renta)",
                        "BANCO",
                        "Resultado")
                .hasSameSizeAs(hoja.tipos());
        assertThat(hoja.colores().keySet()).containsExactlyInAnyOrderElementsOf(hoja.encabezados());
        assertThat(hoja.colores().values()).containsOnly(ColorDeColumna.CELESTE);
        assertThat(hoja.filas())
                .extracting(fila -> fila.subList(0, 8))
                .containsExactly(
                        List.of("000011111", "11111", "250.00", "10.00", "240.00", "1.00", "2.00", "237.00"),
                        List.of("000022222", "22222", "250.00", "10.00", "240.00", "1.00", "2.00", "237.00"),
                        List.of("000033333", "33333", "250.00", "10.00", "240.00", "1.00", "2.00", "237.00"),
                        Arrays.asList("Total", null, "750.00", "30.00", "720.00", "3.00", "6.00", "711.00"));
        assertThat(hoja.filas())
                .extracting(List::getLast)
                .as("el resultado de cada liquidación frente al banco, al final, y si el corte cuadra")
                .containsExactly("Por cruzar", "Rechazada: el crédito no es su pago", "Sin acreditación", "No cuadra");
        assertThat(LibroDeCuadreService.tablaDinamica(columnas(), vista, false).filas())
                .extracting(List::getLast)
                .as("sin estado de cuenta cargado no hay resultado (D-L6)")
                .containsOnlyNulls();
        assertThat(vista.resumen().totales().sumas())
                .as("las sumas de todas las liquidaciones, las mismas del pie de SCR-011 (AP-287)")
                .isEqualTo(SUMAS.mas(SUMAS).mas(SUMAS));
    }

    @Test
    @DisplayName("CP-041-01-13 En la hoja del estado de cuenta va cada movimiento del liquidador, cruce o no, y"
            + " Observaciones dice qué pasa con él: lo que decidió una persona, si ya cruzó en otro corte, si no es de"
            + " ninguna liquidación del corte o cae fuera de sus fechas, si la liquidación tiene varios créditos o si es"
            + " un débito (AP-291)")
    void observacionDeCadaMovimiento() {
        MovimientoBancario confirmado = credito(10, "11111", "237.01");
        MovimientoBancario rechazado = credito(11, "22222", "237.00");
        MovimientoBancario sinLiquidacion = credito(12, "99999", "5.00");
        MovimientoBancario fueraDeFechas = credito(13, "88888", "6.00");
        MovimientoBancario deOtroCorte = credito(14, "77777", "100.00");
        MovimientoBancario deVarios = credito(15, "33333", "237.00");
        MovimientoBancario debito = new MovimientoBancario(
                16,
                FECHA.plusDays(3),
                "DEBITO",
                Money.de("3.00"),
                "DEBITO SINTETICO-11111",
                "D16",
                "11111",
                "PENDIENTE");
        Vista vista = new Vista(
                resumen(List.of()),
                List.of(
                        conCruce(linea(1, "000011111", confirmado, Resultado.CONFIRMADA_CON_DIFERENCIA), 501),
                        conCruce(linea(2, "000022222", rechazado, Resultado.RECHAZADA), 502),
                        sinCredito(3, "000033333", Resultado.COLISION)),
                List.of(sinLiquidacion),
                List.of(confirmado, rechazado, sinLiquidacion, deOtroCorte, deVarios));
        MovimientosDelLibro movimientos = new MovimientosDelLibro(
                List.of(confirmado, rechazado, sinLiquidacion, fueraDeFechas, deOtroCorte, deVarios, debito),
                Set.of(10L, 14L),
                Map.of(501L, "Redondeo del banco", 502L, "Es de otra semana"));

        Hoja hoja = LibroDeCuadreService.estadoDeCuenta(columnas(), vista, movimientos);

        assertThat(hoja.encabezados()).hasSameSizeAs(hoja.tipos());
        assertThat(hoja.filas()).hasSize(8);
        assertThat(hoja.filas().subList(0, 7))
                .extracting(
                        fila -> fila.get(1),
                        fila -> fila.get(5),
                        fila -> fila.get(CRUZA),
                        fila -> fila.get(LIQUIDACION),
                        fila -> fila.get(OBSERVACIONES))
                .containsExactly(
                        tuple("Crédito", "11111", "Sí", "000011111", "Confirmado con diferencia: Redondeo del banco"),
                        tuple(
                                "Crédito",
                                "22222",
                                "No",
                                null,
                                "Rechazado para la liquidación 000022222: Es de otra semana"),
                        tuple("Crédito", "99999", "No", null, "Sin liquidación en este corte"),
                        tuple(
                                "Crédito",
                                "88888",
                                "No",
                                null,
                                "Sin liquidación en este corte, y fuera de sus fechas de pago"),
                        tuple("Crédito", "77777", "No", null, "Cruzado con una liquidación de otro corte"),
                        tuple("Crédito", "33333", "No", null, "Varios créditos para la misma liquidación"),
                        tuple("Débito", "11111", "No", null, "Débito: no se cruza"));
    }

    @Test
    @DisplayName("CP-041-01-19 Al crédito que cruza se le copian las sumas de su liquidación (BANCO, comisión,"
            + " retención de IVA y total del vale) y su diferencia; al pie, el total de los que cruzan dice si cuadra"
            + " (AP-291)")
    void sumasDeLosQueCruzan() {
        MovimientoBancario exacto = credito(10, "11111", "237.00");
        MovimientoBancario conUnCentavo = credito(11, "22222", "237.01");
        MovimientoBancario sinLiquidacion = credito(12, "99999", "5.00");
        Vista vista = new Vista(
                resumen(List.of()),
                List.of(
                        linea(1, "000011111", exacto, Resultado.CONFIRMADA),
                        linea(2, "000022222", conUnCentavo, Resultado.PROPUESTA)),
                List.of(sinLiquidacion),
                List.of(exacto, conUnCentavo, sinLiquidacion));

        Hoja hoja = LibroDeCuadreService.estadoDeCuenta(
                columnas(),
                vista,
                new MovimientosDelLibro(List.of(exacto, conUnCentavo, sinLiquidacion), Set.of(10L, 11L), Map.of()));

        List<String> primera = hoja.filas().getFirst();
        assertThat(primera.subList(SUMA_DE_BANCO, OBSERVACIONES))
                .as("BANCO, comisión, retención de IVA, total del vale y diferencia")
                .containsExactly("237.00", "10.00", "1.00", "250.00", "0.00");
        assertThat(primera.get(OBSERVACIONES)).isEqualTo("Confirmado");
        List<String> conDiferencia = hoja.filas().get(1);
        assertThat(conDiferencia.get(OBSERVACIONES - 1)).isEqualTo("0.01");
        assertThat(conDiferencia.get(OBSERVACIONES)).isEqualTo("Diferencia: por decidir");
        assertThat(hoja.filas().get(2).subList(SUMA_DE_BANCO, OBSERVACIONES)).containsOnlyNulls();
        List<String> total = hoja.filas().getLast();
        assertThat(total.getFirst()).isEqualTo("Total de los que cruzan");
        assertThat(total.get(MONTO)).isEqualTo("474.01");
        assertThat(total.subList(SUMA_DE_BANCO, OBSERVACIONES))
                .containsExactly("474.00", "20.00", "2.00", "500.00", "0.01");
        assertThat(total.get(OBSERVACIONES)).isEqualTo("No cuadra: 2 movimientos cruzan");
    }

    @Test
    @DisplayName("CP-041-01-28 El pago elegido en varios créditos: en la tabla dinámica va en una fila con la fecha del"
            + " último y la suma; en el estado de cuenta todos cruzan, el primero con las sumas, y al pie la"
            + " liquidación cuenta una vez. Los descartados no cruzan y dicen para quién, y los posibles no suman"
            + " (AP-296)")
    void pagoEnVariosCreditosYDescartados() {
        MovimientoBancario primeraParte = credito(20, "11111", "100.00");
        MovimientoBancario segundaParte = new MovimientoBancario(
                21,
                FECHA.plusDays(4),
                "CREDITO",
                Money.de("137.00"),
                "PAGO SINTETICO-11111",
                "D21",
                "11111",
                "PENDIENTE");
        MovimientoBancario descartado = credito(22, "22222", "237.00");
        MovimientoBancario otroDescartado = credito(23, "22222", "237.00");
        MovimientoBancario posible = credito(24, "33333", "237.00");
        MovimientoBancario otroPosible = credito(25, "33333", "237.00");
        LineaDeLiquidacion partida =
                conCreditos(sinCredito(1, "000011111", Resultado.CONFIRMADA), List.of(primeraParte, segundaParte), 6);
        LineaDeLiquidacion ninguna = conCreditos(
                sinCredito(2, "000022222", Resultado.SIN_ACREDITACION), List.of(descartado, otroDescartado), 7);
        LineaDeLiquidacion varias =
                conCreditos(sinCredito(3, "000033333", Resultado.COLISION), List.of(posible, otroPosible), null);
        List<LineaDeLiquidacion> lineas = List.of(partida, ninguna, varias);
        List<MovimientoBancario> todos =
                List.of(primeraParte, segundaParte, descartado, otroDescartado, posible, otroPosible);

        assertThat(partida.pagoEnVariosCreditos()).isTrue();
        assertThat(partida.acreditado()).isEqualTo(Money.de("237.00"));
        assertThat(ninguna.creditosDescartados()).isTrue();
        assertThat(ninguna.acreditado()).isEqualTo(Money.CERO);
        assertThat(varias.acreditado()).isEqualTo(Money.CERO);
        assertThat(Totales.de(lineas, List.of()).acreditado())
                .as("solo el pago elegido")
                .isEqualTo(Money.de("237.00"));

        Hoja hoja = LibroDeCuadreService.estadoDeCuenta(
                columnas(),
                new Vista(resumen(lineas), lineas, List.of(), todos),
                new MovimientosDelLibro(
                        todos, Set.of(20L, 21L), Map.of(6L, "Confirmado por la analista", 7L, "No son su pago")));

        List<String> primera = hoja.filas().get(0);
        assertThat(primera.get(CRUZA)).isEqualTo("Sí");
        assertThat(primera.subList(SUMA_DE_BANCO, OBSERVACIONES))
                .containsExactly("237.00", "10.00", "1.00", "250.00", "0.00");
        assertThat(primera.get(OBSERVACIONES))
                .isEqualTo("Confirmado. Pago en 2 créditos que suman 237.00: la diferencia es la del pago entero");
        List<String> segunda = hoja.filas().get(1);
        assertThat(segunda.get(CRUZA)).isEqualTo("Sí");
        assertThat(segunda.get(LIQUIDACION)).isEqualTo("000011111");
        assertThat(segunda.subList(SUMA_DE_BANCO, OBSERVACIONES)).containsOnlyNulls();
        assertThat(segunda.get(OBSERVACIONES))
                .isEqualTo("Parte del mismo pago: sus sumas y su diferencia van en el crédito del " + FECHA.plusDays(2)
                        + ", documento D20");
        assertThat(hoja.filas().subList(2, 4))
                .extracting(fila -> fila.get(CRUZA), fila -> fila.get(OBSERVACIONES))
                .containsOnly(tuple("No", "Descartado para la liquidación 000022222: No son su pago"));
        assertThat(hoja.filas().subList(4, 6))
                .extracting(fila -> fila.get(CRUZA), fila -> fila.get(OBSERVACIONES))
                .containsOnly(tuple("No", "Varios créditos para la misma liquidación"));
        List<String> total = hoja.filas().getLast();
        assertThat(total.get(MONTO)).isEqualTo("237.00");
        assertThat(total.subList(SUMA_DE_BANCO, OBSERVACIONES))
                .as("la liquidación cuenta una vez")
                .containsExactly("237.00", "10.00", "1.00", "250.00", "0.00");
        assertThat(total.get(OBSERVACIONES)).isEqualTo("Cuadra: 2 movimientos cruzan");
    }

    @Test
    @DisplayName(
            "AP-400 En el resumen, la diferencia y el control van en verde si cuadran al centavo y en rojo si no, y"
                    + " cada fila de liquidaciones lleva el color de su semáforo")
    void tonosDelResumen() {
        Diseno cuadra = control(linea(1, "000011111", credito(10, "11111", "237.00"), Resultado.CONFIRMADA));
        Diseno noCuadra = control(linea(1, "000011111", credito(10, "11111", "237.01"), Resultado.CON_DIFERENCIA));

        // Créditos, BANCO, acreditado, diferencia, control, créditos sin liquidación y los cuatro semáforos
        assertThat(cuadra.tintesDeFila())
                .containsOnly(
                        entry(1, Tono.DESTACADO.normal()),
                        entry(2, Tono.DESTACADO.normal()),
                        entry(3, Tono.DESTACADO.normal()),
                        entry(4, Tono.EXITO.enNegrita()));
        assertThat(cuadra.tintesDeCelda()).containsEntry(new Celda(3, 2), Tono.EXITO.enNegrita());
        assertThat(noCuadra.tintesDeCelda())
                .as("un centavo no cuadra")
                .containsEntry(new Celda(3, 2), Tono.ERROR.enNegrita());
        assertThat(noCuadra.tintesDeFila()).containsEntry(4, Tono.ERROR.enNegrita());
        Map<Semaforo, Tono> tonos = Map.of(
                Semaforo.VERDE, Tono.EXITO,
                Semaforo.AMARILLO, Tono.AVISO,
                Semaforo.ROJO, Tono.ERROR,
                Semaforo.GRIS, Tono.APAGADO);
        for (Semaforo semaforo : Semaforo.values()) {
            int fila = 6 + semaforo.ordinal();
            assertThat(cuadra.tintesDeCelda())
                    .containsEntry(new Celda(fila, 0), tonos.get(semaforo).normal());
            assertThat(cuadra.marcas()).containsEntry(fila, tonos.get(semaforo));
        }
    }

    @Test
    @DisplayName("AP-400 En la tabla dinámica, solo la liquidación conciliada con el banco va en verde; el total, según"
            + " cuadre; sin estado de cuenta no se pinta nada")
    void tonosDeLaTablaDinamica() {
        Vista vista = vista(
                List.of(
                        linea(1, "000011111", credito(10, "11111", "237.00"), Resultado.CONFIRMADA),
                        linea(2, "000022222", credito(11, "22222", "237.00"), Resultado.PROPUESTA)),
                List.of());

        Diseno diseno = LibroDeCuadreService.tablaDinamica(columnas(), vista, true)
                .diseno()
                .orElseThrow();

        assertThat(diseno.tintesDeCelda())
                .containsOnly(
                        entry(new Celda(0, 8), Tono.EXITO.normal()),
                        entry(new Celda(1, 8), Tono.AVISO.enNegrita()),
                        entry(new Celda(2, 8), Tono.EXITO.enNegrita()));
        assertThat(diseno.filasDeTotal()).containsExactly(2);
        assertThat(LibroDeCuadreService.tablaDinamica(
                                columnas(), vista(List.of(sinCredito(1, "000011111")), List.of()), true)
                        .diseno()
                        .orElseThrow()
                        .tintesDeCelda())
                .containsEntry(new Celda(1, 8), Tono.ERROR.enNegrita());
        assertThat(LibroDeCuadreService.tablaDinamica(columnas(), vista, false)
                        .diseno()
                        .orElseThrow()
                        .tintesDeCelda())
                .isEmpty();
    }

    @Test
    @DisplayName("AP-400 En el estado de cuenta, el que cruza va en verde y el que no en ámbar; la diferencia, en rojo;"
            + " el confirmado, con su observación en verde, y el débito, apagado")
    void tonosDelEstadoDeCuenta() {
        MovimientoBancario exacto = credito(10, "11111", "237.00");
        MovimientoBancario conUnCentavo = credito(11, "22222", "237.01");
        MovimientoBancario sinLiquidacion = credito(12, "99999", "5.00");
        MovimientoBancario debito = new MovimientoBancario(
                16, FECHA, "DEBITO", Money.de("3.00"), "DEBITO SINTETICO", "D16", null, "PENDIENTE");
        List<MovimientoBancario> todos = List.of(exacto, conUnCentavo, sinLiquidacion, debito);
        Vista vista = vista(
                List.of(
                        linea(1, "000011111", exacto, Resultado.CONFIRMADA),
                        linea(2, "000022222", conUnCentavo, Resultado.CON_DIFERENCIA)),
                List.of());

        Diseno diseno = LibroDeCuadreService.estadoDeCuenta(
                        columnas(), vista, new MovimientosDelLibro(todos, Set.of(), Map.of()))
                .diseno()
                .orElseThrow();

        assertThat(diseno.tintesDeCelda())
                .containsOnly(
                        entry(new Celda(0, CRUZA), Tono.EXITO.enNegrita()),
                        entry(new Celda(0, OBSERVACIONES), Tono.EXITO.soloTexto()),
                        entry(new Celda(1, CRUZA), Tono.EXITO.enNegrita()),
                        entry(new Celda(1, OBSERVACIONES - 1), Tono.ERROR.enNegrita()),
                        entry(new Celda(2, CRUZA), Tono.AVISO.enNegrita()),
                        entry(new Celda(3, CRUZA), Tono.AVISO.enNegrita()),
                        entry(new Celda(4, OBSERVACIONES), Tono.ERROR.enNegrita()));
        assertThat(diseno.tintesDeFila()).containsOnly(entry(3, Tono.APAGADO.normal()));
        assertThat(diseno.filasDeTotal()).containsExactly(4);
    }

    @Test
    @DisplayName("AP-400 En la base, solo el vale que incumple una fórmula del pack va en rojo, no el que no se pudo"
            + " comprobar; los rechazados van sin cebra ni columnas fijas, también sin filas")
    void tonosDeLaBase() {
        List<Vale> vales = List.of(vale(Optional.of("Sí")), vale(Optional.of("No: F-01")), vale(Optional.empty()));

        Hoja base = LibroDeCuadreService.base("Base normalizada", columnas(), vales, Map.of(), false, Optional.empty());
        Diseno diseno = base.diseno().orElseThrow();

        int cumple = base.encabezados().indexOf("¿Cumple las fórmulas del pack?");
        assertThat(diseno.tintesDeCelda()).containsOnly(entry(new Celda(1, cumple), Tono.ERROR.enNegrita()));
        assertThat(diseno.cebra()).isTrue();
        assertThat(diseno.columnasFijas()).isEqualTo(2);
        assertThat(diseno.anchos())
                .as("el valor más largo de la columna")
                .containsEntry("Archivo", "archivo-sintetico.xls".length() + 3)
                .containsEntry("Fila", 10)
                .containsEntry("¿Cumple las fórmulas del pack?", 28);
        Hoja rechazados =
                LibroDeCuadreService.base("Rechazados", columnas(), List.of(), Map.of(), true, Optional.empty());
        assertThat(rechazados.filas()).isEmpty();
        assertThat(rechazados.diseno().orElseThrow().cebra()).isFalse();
        assertThat(rechazados.diseno().orElseThrow().columnasFijas()).isZero();
    }

    private static Diseno control(LineaDeLiquidacion linea) {
        Diseno.Constructor diseno = Diseno.con("276CF0");
        LibroDeCuadreService.control(vista(List.of(linea), List.of()), new ArrayList<>(), diseno);
        return diseno.listo();
    }

    private static Vale vale(Optional<String> formulas) {
        return new Vale(
                new ValeDelLibro(1, 1, null, 2, "{}", "NORMALIZADA", false, null, "VISA", null, null, null, null, null),
                "archivo-sintetico.xls",
                Map.of(),
                formulas);
    }

    /** La misma línea con varios créditos (AP-296) y, si lo hay, el cruce que los decidió. */
    private static LineaDeLiquidacion conCreditos(
            LineaDeLiquidacion linea, List<MovimientoBancario> creditos, Integer cruce) {
        Money suma = creditos.stream().map(MovimientoBancario::valor).reduce(Money.CERO, Money::mas);
        boolean pagada = linea.resultado() == Resultado.CONFIRMADA;
        return new LineaDeLiquidacion(
                linea.liquidacionId(),
                linea.bancoId(),
                linea.numeroLiquidacion(),
                linea.fechaCorte(),
                linea.valorEsperado(),
                Optional.empty(),
                pagada ? Optional.of(suma.menos(linea.valorEsperado())) : Optional.empty(),
                linea.resultado(),
                Optional.ofNullable(cruce).map(Integer::longValue),
                pagada ? Optional.of(FECHA.plusDays(4)) : Optional.empty(),
                linea.fechaPagoDelLiquidador(),
                linea.numeroLiquidacion5d(),
                linea.sumas(),
                creditos);
    }

    private static LibroDeCuadreService.Columnas columnas() {
        return LibroDeCuadreService.Columnas.de(List.of(), List.of());
    }

    private static Vista vista(List<LineaDeLiquidacion> lineas, List<MovimientoBancario> sinLiquidacion) {
        return new Vista(resumen(lineas), lineas, sinLiquidacion, List.of());
    }

    private static Resumen resumen(List<LineaDeLiquidacion> lineas) {
        return new Resumen(Map.of(), Map.of(), Totales.de(lineas, List.of()), 0);
    }

    private static MovimientoBancario credito(long id, String cincoDigitos, String monto) {
        return new MovimientoBancario(
                id,
                FECHA.plusDays(2),
                "CREDITO",
                Money.de(monto),
                "PAGO SINTETICO-" + cincoDigitos,
                "D" + id,
                cincoDigitos,
                "PENDIENTE");
    }

    private static LineaDeLiquidacion linea(long id, String numero, MovimientoBancario credito, Resultado resultado) {
        return new LineaDeLiquidacion(
                id,
                1,
                Optional.of(numero),
                Optional.of(FECHA),
                SUMAS.depositoEsperado(),
                Optional.of(credito),
                Optional.of(credito.valor().menos(SUMAS.depositoEsperado())),
                resultado,
                Optional.empty(),
                Optional.empty(),
                Optional.of(FECHA.plusDays(2)),
                Optional.of(numero.substring(numero.length() - 5)),
                SUMAS);
    }

    private static LineaDeLiquidacion sinCredito(long id, String numero) {
        return sinCredito(id, numero, Resultado.SIN_ACREDITACION);
    }

    /** La misma línea, con el cruce bancario cuya decisión quedó en la auditoría. */
    private static LineaDeLiquidacion conCruce(LineaDeLiquidacion linea, long cruce) {
        return new LineaDeLiquidacion(
                linea.liquidacionId(),
                linea.bancoId(),
                linea.numeroLiquidacion(),
                linea.fechaCorte(),
                linea.valorEsperado(),
                linea.acreditacion(),
                linea.diferencia(),
                linea.resultado(),
                Optional.of(cruce),
                linea.fechaPagoReal(),
                linea.fechaPagoDelLiquidador(),
                linea.numeroLiquidacion5d(),
                linea.sumas());
    }

    private static LineaDeLiquidacion sinCredito(long id, String numero, Resultado resultado) {
        return new LineaDeLiquidacion(
                id,
                1,
                Optional.of(numero),
                Optional.of(FECHA),
                SUMAS.depositoEsperado(),
                Optional.empty(),
                Optional.empty(),
                resultado,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.of(numero.substring(numero.length() - 5)),
                SUMAS);
    }
}
