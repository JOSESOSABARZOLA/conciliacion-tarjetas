package com.veris.conciliacion.api.web.estadocuenta;

import java.time.LocalDate;
import java.util.List;

/** Las respuestas de la conciliación contra el estado de cuenta (contrato 0.17.0-borrador; AP-226, AP-277). */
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
            int pendientesLegitimos,
            int confirmadasConDiferencia,
            SemaforoResponse semaforo) {}

    /** Cuántas liquidaciones hay de cada color del semáforo (AP-277). */
    public record SemaforoResponse(int verde, int amarillo, int rojo, int gris) {}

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
            String semaforo,
            Long cruceBancarioId,
            LocalDate fechaPagoReal,
            LocalDate fechaPago,
            String origenFechaPago) {}

    /** 200 de {@code GET /cortes/{id}/estado-cuenta}. */
    public record EstadoDeCuentaResponse(
            ResumenResponse resumen,
            List<LiquidacionResponse> liquidaciones,
            List<MovimientoResponse> creditosSinLiquidacion) {}
}
