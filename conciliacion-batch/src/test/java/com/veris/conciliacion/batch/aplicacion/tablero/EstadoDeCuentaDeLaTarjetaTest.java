package com.veris.conciliacion.batch.aplicacion.tablero;

import static org.assertj.core.api.Assertions.assertThat;

import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.LineaDeLiquidacion;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.Resultado;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.Resumen;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.Semaforo;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.Totales;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.Vista;
import com.veris.conciliacion.batch.aplicacion.tablero.TableroQueryService.EstadoDeCuentaDeLaTarjeta;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService.SumasDeLiquidacion;
import com.veris.conciliacion.core.canonical.Money;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Tablero: el estado de cuenta en la tarjeta del liquidador (CA-050-01; AP-286)")
class EstadoDeCuentaDeLaTarjetaTest {

    @Test
    @DisplayName(
            "CP-050-01-13 La tarjeta cuenta las liquidaciones del corte, las conciliadas por una persona, con o sin"
                    + " una diferencia aceptada, y cuántas hay de cada color del semáforo de SCR-011")
    void cuentaComoLaVista() {
        List<Resultado> resultados = List.of(
                Resultado.CONFIRMADA,
                Resultado.CONFIRMADA_CON_DIFERENCIA,
                Resultado.PROPUESTA,
                Resultado.SIN_ACREDITACION,
                Resultado.PENDIENTE_LEGITIMO);
        Vista vista = vista(resultados);

        Optional<EstadoDeCuentaDeLaTarjeta> tarjeta = EstadoDeCuentaDeLaTarjeta.de(true, () -> Optional.of(vista));

        assertThat(tarjeta).contains(new EstadoDeCuentaDeLaTarjeta(5, 2, 3, 0, 1, 1));
    }

    @Test
    @DisplayName("CP-050-01-13 Sin ningún estado de cuenta cargado la tarjeta no lo muestra, y la vista ni se calcula;"
            + " un corte sin liquidaciones tampoco")
    void sinEstadoDeCuenta() {
        AtomicBoolean calculada = new AtomicBoolean();

        assertThat(EstadoDeCuentaDeLaTarjeta.de(false, () -> {
                    calculada.set(true);
                    return Optional.of(vista(List.of(Resultado.CONFIRMADA)));
                }))
                .isEmpty();
        assertThat(calculada).isFalse();
        assertThat(EstadoDeCuentaDeLaTarjeta.de(true, () -> Optional.of(vista(List.of()))))
                .isEmpty();
        assertThat(EstadoDeCuentaDeLaTarjeta.de(true, Optional::empty)).isEmpty();
    }

    /** Una vista con una liquidación por resultado y el resumen que contaría el servicio. */
    private static Vista vista(List<Resultado> resultados) {
        Map<Resultado, Integer> porResultado = new EnumMap<>(Resultado.class);
        Map<Semaforo, Integer> porSemaforo = new EnumMap<>(Semaforo.class);
        List<LineaDeLiquidacion> lineas = resultados.stream()
                .map(resultado -> new LineaDeLiquidacion(
                        resultado.ordinal(),
                        1,
                        Optional.of("LIQ-" + resultado.ordinal()),
                        Optional.of(LocalDate.of(2026, 11, 10)),
                        Money.de("100.00"),
                        Optional.empty(),
                        Optional.empty(),
                        resultado,
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty(),
                        SumasDeLiquidacion.SIN_VALES))
                .toList();
        lineas.forEach(linea -> {
            porResultado.merge(linea.resultado(), 1, Integer::sum);
            porSemaforo.merge(linea.semaforo(), 1, Integer::sum);
        });
        return new Vista(
                new Resumen(
                        porResultado,
                        porSemaforo,
                        new Totales(Money.CERO, Money.CERO, 0, Money.CERO, SumasDeLiquidacion.SIN_VALES),
                        0),
                lineas,
                List.of(),
                List.of());
    }
}
