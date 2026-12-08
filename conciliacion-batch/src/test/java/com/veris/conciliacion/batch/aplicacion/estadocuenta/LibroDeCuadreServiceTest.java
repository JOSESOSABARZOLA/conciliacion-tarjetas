package com.veris.conciliacion.batch.aplicacion.estadocuenta;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.LineaDeLiquidacion;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.MovimientosDelLibro;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.Resultado;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.Resumen;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.Totales;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.Vista;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService.MovimientoBancario;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService.SumasDeLiquidacion;
import com.veris.conciliacion.batch.excel.LibroDeSalida.Hoja;
import com.veris.conciliacion.core.canonical.Money;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Libro de cuadre: tabla dinámica y estado de cuenta (CA-041-01; AP-286, AP-291)")
class LibroDeCuadreServiceTest {

    private static final LocalDate FECHA = LocalDate.of(2026, 11, 10);
    /** Comisión 10.00, valor a pagar 240.00 y retenciones 1.00 y 2.00: depósito esperado 237.00. */
    private static final SumasDeLiquidacion SUMAS =
            new SumasDeLiquidacion(2, Money.de("10.00"), Money.de("240.00"), Money.de("1.00"), Money.de("2.00"));

    private static final int VALES = 3;
    private static final int DEPOSITO = 9;
    private static final int MONTO_ACREDITADO = 13;
    private static final int DIFERENCIA = 14;
    private static final int RESULTADO = 15;

    /** Columnas de la hoja del estado de cuenta (AP-291). */
    private static final int MONTO = 4;

    private static final int CRUZA = 6;
    private static final int LIQUIDACION = 7;
    private static final int SUMA_DE_BANCO = 8;
    private static final int OBSERVACIONES = 13;

    @Test
    @DisplayName(
            "CP-041-01-11 La tabla dinámica lleva por liquidación sus sumas y su crédito, y una fila de totales con el"
                    + " control; el crédito que una persona rechazó no se muestra ni se suma")
    void conEstadoDeCuenta() {
        Vista vista = vista(
                List.of(
                        linea(1, "000011111", credito(10, "11111", "237.00"), Resultado.POR_CRUZAR),
                        linea(2, "000022222", credito(11, "22222", "237.00"), Resultado.RECHAZADA)),
                List.of());

        Hoja hoja = LibroDeCuadreService.tablaDinamica(columnas(), vista, true);

        assertThat(hoja.encabezados()).hasSameSizeAs(hoja.tipos());
        assertThat(hoja.filas()).hasSize(3);
        List<String> primera = hoja.filas().getFirst();
        assertThat(primera.subList(0, 2)).containsExactly("000011111", "11111");
        assertThat(primera.get(VALES)).isEqualTo("2");
        assertThat(primera.subList(4, DEPOSITO + 1))
                .containsExactly("250.00", "10.00", "240.00", "1.00", "2.00", "237.00");
        assertThat(primera.get(MONTO_ACREDITADO)).isEqualTo("237.00");
        assertThat(primera.get(DIFERENCIA)).isEqualTo("0.00");
        assertThat(primera.get(RESULTADO)).isEqualTo("Por cruzar");
        List<String> rechazada = hoja.filas().get(1);
        assertThat(rechazada.subList(10, DIFERENCIA + 1)).containsOnlyNulls();
        assertThat(rechazada.get(RESULTADO)).startsWith("Rechazada");
        List<String> total = hoja.filas().getLast();
        assertThat(total.getFirst()).isEqualTo("Total");
        assertThat(total.get(VALES)).isEqualTo("4");
        assertThat(total.subList(4, DEPOSITO + 1))
                .as("las sumas de todas las liquidaciones, las mismas del pie de SCR-011 (AP-287)")
                .containsExactly("500.00", "20.00", "480.00", "2.00", "4.00", "474.00");
        assertThat(vista.resumen().totales().sumas()).isEqualTo(SUMAS.mas(SUMAS));
        assertThat(total.get(MONTO_ACREDITADO)).isEqualTo("237.00");
        assertThat(total.get(DIFERENCIA)).isEqualTo("-237.00");
        assertThat(total.get(RESULTADO)).isEqualTo("No cuadra");
    }

    @Test
    @DisplayName("CP-041-01-12 Sin estado de cuenta cargado, la tabla dinámica lleva las sumas y los totales de cada"
            + " liquidación, sin la parte del banco (D-L6)")
    void sinEstadoDeCuenta() {
        Vista vista = vista(List.of(sinCredito(1, "000011111")), List.of());

        Hoja hoja = LibroDeCuadreService.tablaDinamica(columnas(), vista, false);

        List<String> fila = hoja.filas().getFirst();
        assertThat(fila.get(DEPOSITO)).isEqualTo("237.00");
        assertThat(fila.subList(10, 17)).containsOnlyNulls();
        List<String> total = hoja.filas().getLast();
        assertThat(total.get(DEPOSITO)).isEqualTo("237.00");
        assertThat(total.subList(10, 17)).containsOnlyNulls();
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
