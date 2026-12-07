package com.veris.conciliacion.batch.aplicacion.estadocuenta;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.LineaDeLiquidacion;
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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Libro de cuadre: tabla dinámica y estado de cuenta (CA-041-01; AP-286)")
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
    @DisplayName("CP-041-01-13 En la hoja del estado de cuenta, cada crédito dice con qué liquidación cruza, si no"
            + " corresponde a ninguna, si tiene varias posibles o si ya cruzó en otro corte")
    void situacionDeCadaCredito() {
        MovimientoBancario propio = credito(10, "11111", "237.00");
        MovimientoBancario sinLiquidacion = credito(11, "99999", "5.00");
        MovimientoBancario deVarias = credito(12, "22222", "237.00");
        MovimientoBancario deOtroCorte = credito(13, "77777", "100.00");
        Vista vista = new Vista(
                resumen(List.of()),
                List.of(linea(1, "000011111", propio, Resultado.PROPUESTA), sinCredito(2, "000022222")),
                List.of(sinLiquidacion),
                List.of(propio, sinLiquidacion, deVarias, deOtroCorte));

        Hoja hoja = LibroDeCuadreService.estadoDeCuenta(vista);

        assertThat(hoja.filas())
                .extracting(fila -> fila.get(4), fila -> fila.get(5), fila -> fila.get(6))
                .containsExactly(
                        tuple("11111", "000011111", "Por confirmar"),
                        tuple("99999", null, "Sin liquidación en este corte"),
                        tuple("22222", null, "Varios créditos o liquidaciones posibles: vea el semáforo"),
                        tuple("77777", null, "Cruzado con una liquidación de otro corte"));
    }

    private static LibroDeCuadreService.Columnas columnas() {
        return LibroDeCuadreService.Columnas.de(List.of(), List.of());
    }

    private static Vista vista(List<LineaDeLiquidacion> lineas, List<MovimientoBancario> sinLiquidacion) {
        return new Vista(resumen(lineas), lineas, sinLiquidacion, List.of());
    }

    private static Resumen resumen(List<LineaDeLiquidacion> lineas) {
        return new Resumen(Map.of(), Map.of(), Totales.de(lineas, List.of()));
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
        return new LineaDeLiquidacion(
                id,
                1,
                Optional.of(numero),
                Optional.of(FECHA),
                SUMAS.depositoEsperado(),
                Optional.empty(),
                Optional.empty(),
                Resultado.SIN_ACREDITACION,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.of(numero.substring(numero.length() - 5)),
                SUMAS);
    }
}
