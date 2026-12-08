package com.veris.conciliacion.batch.aplicacion.exportacion;

import static org.assertj.core.api.Assertions.assertThat;

import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.LineaDeLiquidacion;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.Resultado;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService.MovimientoBancario;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService.SumasDeLiquidacion;
import com.veris.conciliacion.core.canonical.Money;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Reporte para el liquidador: la hoja de acreditaciones con tolerancia cero (OPA-083; AP-277, AP-296)")
class ReporteBancoAcreditacionesTest {

    private static final LocalDate FECHA = LocalDate.of(2026, 11, 19);
    private static final Money ESPERADO = Money.de("250.00");
    private static final MovimientoBancario CREDITO = new MovimientoBancario(
            10, FECHA, "CREDITO", Money.de("250.01"), "PAGO SINTETICO 12345", null, "12345", "PENDIENTE");

    @Test
    @DisplayName("CP-052-01-6 Va la acreditación con otro monto, la decida o no una persona, y la liquidación sin pago,"
            + " también si se rechazó su único crédito; no va lo que cuadra, la colisión ni el pendiente legítimo")
    void situacion() {
        Money centavo = Money.de("0.01");

        assertThat(ReporteBancoService.situacion(linea(centavo, Resultado.CON_DIFERENCIA)))
                .contains("Con diferencia");
        assertThat(ReporteBancoService.situacion(linea(centavo, Resultado.PROPUESTA)))
                .contains("Con diferencia");
        assertThat(ReporteBancoService.situacion(linea(centavo, Resultado.CONFIRMADA_CON_DIFERENCIA)))
                .contains("Aceptada con diferencia");
        assertThat(ReporteBancoService.situacion(linea(null, Resultado.SIN_ACREDITACION)))
                .contains("Sin acreditación");
        assertThat(ReporteBancoService.situacion(linea(centavo, Resultado.RECHAZADA)))
                .contains("Sin acreditación");
        assertThat(ReporteBancoService.situacion(linea(Money.CERO, Resultado.PROPUESTA)))
                .isEmpty();
        assertThat(ReporteBancoService.situacion(linea(Money.CERO, Resultado.CONFIRMADA)))
                .isEmpty();
        assertThat(ReporteBancoService.situacion(linea(Money.CERO, Resultado.POR_CRUZAR)))
                .isEmpty();
        assertThat(ReporteBancoService.situacion(linea(null, Resultado.COLISION)))
                .isEmpty();
        assertThat(ReporteBancoService.situacion(linea(null, Resultado.PENDIENTE_LEGITIMO)))
                .isEmpty();
    }

    @Test
    @DisplayName("CP-052-01-7 La aceptada con diferencia lleva su crédito y su diferencia; la rechazada, sin el crédito"
            + " que no era suyo")
    void columnas() {
        assertThat(ReporteBancoService.acreditacion(
                        linea(Money.de("0.01"), Resultado.CONFIRMADA_CON_DIFERENCIA), "Aceptada con diferencia"))
                .isEqualTo(Arrays.asList(
                        "LIQ-1", "250.00", "250.01", "0.01", FECHA.toString(), "Aceptada con diferencia"));
        assertThat(ReporteBancoService.acreditacion(linea(Money.de("0.01"), Resultado.RECHAZADA), "Sin acreditación"))
                .isEqualTo(Arrays.asList("LIQ-1", "250.00", null, null, null, "Sin acreditación"));
    }

    @Test
    @DisplayName("CP-052-01-8 El pago aceptado en varios créditos lleva su suma, su diferencia y la fecha del último;"
            + " la liquidación cuyos créditos se descartaron va sin ninguno (AP-296)")
    void pagoEnVariosCreditos() {
        MovimientoBancario primero = new MovimientoBancario(
                11, FECHA, "CREDITO", Money.de("100.00"), "PAGO SINTETICO 12345", null, "12345", "PENDIENTE");
        MovimientoBancario segundo = new MovimientoBancario(
                12,
                FECHA.plusDays(1),
                "CREDITO",
                Money.de("150.01"),
                "PAGO SINTETICO 12345",
                null,
                "12345",
                "PENDIENTE");
        LineaDeLiquidacion aceptada =
                conCreditos(Resultado.CONFIRMADA_CON_DIFERENCIA, Money.de("0.01"), List.of(primero, segundo));
        LineaDeLiquidacion descartada = conCreditos(Resultado.SIN_ACREDITACION, null, List.of(primero, segundo));

        assertThat(ReporteBancoService.situacion(aceptada)).contains("Aceptada con diferencia");
        assertThat(ReporteBancoService.acreditacion(aceptada, "Aceptada con diferencia"))
                .isEqualTo(Arrays.asList(
                        "LIQ-1", "250.00", "250.01", "0.01", FECHA.plusDays(1).toString(), "Aceptada con diferencia"));
        assertThat(ReporteBancoService.situacion(descartada)).contains("Sin acreditación");
        assertThat(ReporteBancoService.acreditacion(descartada, "Sin acreditación"))
                .isEqualTo(Arrays.asList("LIQ-1", "250.00", null, null, null, "Sin acreditación"));
    }

    private static LineaDeLiquidacion conCreditos(
            Resultado resultado, Money diferencia, List<MovimientoBancario> creditos) {
        return new LineaDeLiquidacion(
                1,
                1,
                Optional.of("LIQ-1"),
                Optional.of(FECHA.minusDays(2)),
                ESPERADO,
                Optional.empty(),
                Optional.ofNullable(diferencia),
                resultado,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                SumasDeLiquidacion.SIN_VALES,
                creditos);
    }

    /** @param diferencia nula si no tiene acreditación */
    private static LineaDeLiquidacion linea(Money diferencia, Resultado resultado) {
        return new LineaDeLiquidacion(
                1,
                1,
                Optional.of("LIQ-1"),
                Optional.of(FECHA.minusDays(2)),
                ESPERADO,
                Optional.ofNullable(diferencia).map(monto -> CREDITO),
                Optional.ofNullable(diferencia),
                resultado,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                SumasDeLiquidacion.SIN_VALES);
    }
}
