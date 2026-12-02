package com.veris.conciliacion.batch.aplicacion.estadocuenta;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.LineaDeLiquidacion;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.Resultado;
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
            "CP-041-03-5 Un crédito que es el único candidato de dos liquidaciones no se propone a ninguna: las dos"
                    + " quedan en colisión, sin acreditación, y las demás no cambian")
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
                        tuple(4L, Resultado.CON_DIFERENCIA));
        assertThat(resultado.get(0).acreditacion()).isEmpty();
        assertThat(resultado.get(0).diferencia()).isEmpty();
        assertThat(resultado.get(0).valorEsperado()).isEqualTo(MONTO);
        assertThat(resultado.get(2)).isSameAs(lineas.get(2));
        assertThat(resultado.get(3)).isSameAs(lineas.get(3));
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
                Optional.empty());
    }
}
