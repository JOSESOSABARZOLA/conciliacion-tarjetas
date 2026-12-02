package com.veris.conciliacion.api.web.estadocuenta;

import java.time.LocalDate;
import java.util.List;

/** Las respuestas de la conciliación contra el estado de cuenta (contrato 0.11.0-borrador, AP-226). */
public final class EstadoDeCuentaResponses {

    private EstadoDeCuentaResponses() {}

    /** {@code ResumenEstadoDeCuenta}. */
    public record ResumenResponse(
            int propuestas,
            int confirmadas,
            int rechazadas,
            int porCruzar,
            int conDiferencia,
            int colisiones,
            int sinAcreditacion,
            int pendientesLegitimos) {}

    /** {@code MovimientoDeEstadoDeCuenta}. */
    public record MovimientoResponse(
            long partidaId, LocalDate fecha, String monto, String concepto, String documento, String liquidacion5d) {}

    /** {@code LiquidacionContraEstadoDeCuenta}. */
    public record LiquidacionResponse(
            long liquidacionId,
            String numeroLiquidacion,
            LocalDate fechaCorte,
            String valorEsperado,
            MovimientoResponse acreditacion,
            String diferencia,
            String resultado,
            Long cruceBancarioId,
            LocalDate fechaPagoReal) {}

    /** 200 de {@code GET /cortes/{id}/estado-cuenta}. */
    public record EstadoDeCuentaResponse(
            ResumenResponse resumen,
            List<LiquidacionResponse> liquidaciones,
            List<MovimientoResponse> creditosSinLiquidacion) {}
}
