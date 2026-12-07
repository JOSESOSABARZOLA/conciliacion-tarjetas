package com.veris.conciliacion.batch.aplicacion.estadocuenta;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.FechaDePago;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.LineaDeLiquidacion;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.OrigenFechaPago;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.Resultado;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.Semaforo;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService.MovimientoBancario;
import com.veris.conciliacion.core.canonical.Money;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Estado de cuenta: un crédito con varias liquidaciones (CA-041-03; RC-01, AP-245)")
class EstadoDeCuentaQueryServiceTest {

    private static final LocalDate FECHA = LocalDate.of(2026, 11, 19);
    private static final Money MONTO = Money.de("250.00");

    @Test
    @DisplayName(
            "CP-041-03-5 Un crédito que es el único candidato de varias liquidaciones, con el mismo monto o con otro,"
                    + " no se propone a ninguna: todas quedan en colisión, sin acreditación, y las demás no cambian")
    void creditoCompartido() {
        MovimientoBancario compartido = credito(10, "12345");
        MovimientoBancario propio = credito(11, "67890");
        List<LineaDeLiquidacion> lineas = List.of(
                porCruzar(1, compartido), porCruzar(2, compartido), porCruzar(3, propio), conDiferencia(4, compartido));

        List<LineaDeLiquidacion> resultado = EstadoDeCuentaQueryService.conCreditosCompartidosEnColision(lineas);

        assertThat(resultado)
                .extracting(LineaDeLiquidacion::liquidacionId, LineaDeLiquidacion::resultado)
                .containsExactly(
                        tuple(1L, Resultado.COLISION),
                        tuple(2L, Resultado.COLISION),
                        tuple(3L, Resultado.POR_CRUZAR),
                        tuple(4L, Resultado.COLISION));
        assertThat(resultado.get(0).acreditacion()).isEmpty();
        assertThat(resultado.get(0).diferencia()).isEmpty();
        assertThat(resultado.get(0).valorEsperado()).isEqualTo(MONTO);
        assertThat(resultado.get(2)).isSameAs(lineas.get(2));
        assertThat(resultado.get(3).acreditacion()).isEmpty();
    }

    @Test
    @DisplayName("AP-285 La fecha de pago que se muestra es la de la acreditación confirmada y, si no la hay, la del"
            + " liquidador; sin ninguna, no hay fecha. No cambia el resultado ni el semáforo")
    void fechaDePago() {
        LineaDeLiquidacion base = linea(1, credito(10, "12345"), Money.CERO, Resultado.POR_CRUZAR);
        LocalDate acreditada = FECHA.plusDays(1);

        LineaDeLiquidacion conLasDos = conFechas(base, Optional.of(acreditada), Optional.of(FECHA));
        LineaDeLiquidacion soloLiquidador = conFechas(base, Optional.empty(), Optional.of(FECHA));
        LineaDeLiquidacion soloReal = conFechas(base, Optional.of(acreditada), Optional.empty());

        assertThat(conLasDos.fechaDePago()).contains(new FechaDePago(acreditada, OrigenFechaPago.ESTADO_DE_CUENTA));
        assertThat(soloLiquidador.fechaDePago()).contains(new FechaDePago(FECHA, OrigenFechaPago.LIQUIDADOR));
        assertThat(soloReal.fechaDePago()).contains(new FechaDePago(acreditada, OrigenFechaPago.ESTADO_DE_CUENTA));
        assertThat(base.fechaDePago()).isEmpty();
        assertThat(List.of(conLasDos, soloLiquidador, soloReal))
                .extracting(LineaDeLiquidacion::resultado, LineaDeLiquidacion::semaforo)
                .containsOnly(tuple(base.resultado(), base.semaforo()));
    }

    @Test
    @DisplayName(
            "CP-041-01-5 Semáforo con tolerancia cero: verde si cuadra al centavo o una persona aceptó la diferencia;"
                    + " amarillo si hay que decidir; rojo si falta el pago; gris si se paga el mes siguiente (AP-277)")
    void semaforo() {
        MovimientoBancario credito = credito(10, "12345");
        Money centavo = Money.de("0.01");

        assertThat(linea(1, credito, Money.CERO, Resultado.POR_CRUZAR).semaforo())
                .isEqualTo(Semaforo.VERDE);
        assertThat(linea(1, credito, Money.CERO, Resultado.PROPUESTA).semaforo())
                .isEqualTo(Semaforo.VERDE);
        assertThat(linea(1, credito, Money.CERO, Resultado.CONFIRMADA).semaforo())
                .isEqualTo(Semaforo.VERDE);
        assertThat(linea(1, credito, centavo, Resultado.CONFIRMADA_CON_DIFERENCIA)
                        .semaforo())
                .isEqualTo(Semaforo.VERDE);
        assertThat(linea(1, credito, centavo, Resultado.PROPUESTA).semaforo()).isEqualTo(Semaforo.AMARILLO);
        assertThat(linea(1, credito, centavo.negado(), Resultado.PROPUESTA).semaforo())
                .isEqualTo(Semaforo.AMARILLO);
        assertThat(linea(1, credito, centavo, Resultado.CON_DIFERENCIA).semaforo())
                .isEqualTo(Semaforo.AMARILLO);
        assertThat(linea(1, credito, Money.CERO, Resultado.COLISION).semaforo()).isEqualTo(Semaforo.AMARILLO);
        assertThat(linea(1, credito, Money.CERO, Resultado.SIN_ACREDITACION).semaforo())
                .isEqualTo(Semaforo.ROJO);
        assertThat(linea(1, credito, centavo, Resultado.RECHAZADA).semaforo()).isEqualTo(Semaforo.ROJO);
        assertThat(linea(1, credito, Money.CERO, Resultado.PENDIENTE_LEGITIMO).semaforo())
                .isEqualTo(Semaforo.GRIS);
        assertThat(linea(1, credito, centavo, Resultado.PROPUESTA).conDiferencia())
                .isTrue();
        assertThat(linea(1, credito, Money.CERO, Resultado.PROPUESTA).conDiferencia())
                .isFalse();
    }

    private static MovimientoBancario credito(long id, String cincoDigitos) {
        return new MovimientoBancario(
                id, FECHA, "CREDITO", MONTO, "PAGO SINTETICO " + cincoDigitos, null, cincoDigitos, "PENDIENTE");
    }

    private static LineaDeLiquidacion porCruzar(long liquidacionId, MovimientoBancario credito) {
        return linea(liquidacionId, credito, Money.CERO, Resultado.POR_CRUZAR);
    }

    private static LineaDeLiquidacion conDiferencia(long liquidacionId, MovimientoBancario credito) {
        return linea(liquidacionId, credito, Money.de("0.01"), Resultado.CON_DIFERENCIA);
    }

    private static LineaDeLiquidacion linea(
            long liquidacionId, MovimientoBancario credito, Money diferencia, Resultado resultado) {
        return new LineaDeLiquidacion(
                liquidacionId,
                1,
                Optional.of("LIQ-" + liquidacionId),
                Optional.of(FECHA.minusDays(2)),
                MONTO,
                Optional.of(credito),
                Optional.of(diferencia),
                resultado,
                Optional.empty(),
                Optional.empty(),
                Optional.empty());
    }

    private static LineaDeLiquidacion conFechas(
            LineaDeLiquidacion linea, Optional<LocalDate> real, Optional<LocalDate> delLiquidador) {
        return new LineaDeLiquidacion(
                linea.liquidacionId(),
                linea.bancoId(),
                linea.numeroLiquidacion(),
                linea.fechaCorte(),
                linea.valorEsperado(),
                linea.acreditacion(),
                linea.diferencia(),
                linea.resultado(),
                linea.cruceBancarioId(),
                real,
                delLiquidador);
    }
}
