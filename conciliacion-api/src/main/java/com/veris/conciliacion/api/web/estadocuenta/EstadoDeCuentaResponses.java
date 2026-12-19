package com.veris.conciliacion.api.web.estadocuenta;

import java.time.LocalDate;
import java.util.List;

/**
 * Las respuestas de la conciliación contra el estado de cuenta (contrato 0.28.0-borrador; AP-226, AP-277, AP-286,
 * AP-293, AP-296, AP-372).
 */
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
            SemaforoResponse semaforo,
            TotalesResponse totales,
            CreditosSinLiquidacionResponse creditosSinLiquidacion,
            boolean bancoListo,
            int liquidacionesPorDecidir,
            int porConfirmarExactos,
            String montoPorConfirmarExactos) {}

    /** 200 de {@code POST /cortes/{id}/estado-cuenta/confirmar-exactos} (OPA-087; AP-372). */
    public record ConfirmacionEnBloqueResponse(
            int confirmados, List<OmitidoResponse> omitidos, ResumenResponse resumen) {}

    /** Un cruce que no entró en el bloque, con su motivo. */
    public record OmitidoResponse(long cruceId, String motivo) {}

    /** El control total del corte (AP-286), con las sumas de los vales de todas sus liquidaciones (AP-287). */
    public record TotalesResponse(
            String valorEsperado, String acreditado, String diferencia, boolean cuadra, SumasResponse sumas) {}

    /** Los créditos del periodo que no corresponden a ninguna liquidación del corte, y su suma (AP-286). */
    public record CreditosSinLiquidacionResponse(int conteo, String monto) {}

    /** {@code SumasDeLiquidacion}: las de sus vales sin rechazados ni anulados (AP-286). */
    public record SumasResponse(
            int vales,
            String totalVale,
            String comision,
            String valorPago,
            String retencionIva,
            String retencionRenta) {}

    /** Cuántas liquidaciones hay de cada color del semáforo (AP-277). */
    public record SemaforoResponse(int verde, int amarillo, int rojo, int gris) {}

    /** {@code MovimientoDeEstadoDeCuenta}. */
    public record MovimientoResponse(
            long partidaId, LocalDate fecha, String monto, String concepto, String documento, String liquidacion5d) {}

    /**
     * {@code LiquidacionContraEstadoDeCuenta}. {@code valesDesde} y {@code valesHasta}: la fecha del vale más antiguo y
     * la del más reciente de la liquidación, tal como constan en el archivo; solo para mostrar (AP-442).
     */
    public record LiquidacionResponse(
            long liquidacionId,
            String numeroLiquidacion,
            LocalDate fechaCorte,
            LocalDate valesDesde,
            LocalDate valesHasta,
            String valorEsperado,
            MovimientoResponse acreditacion,
            CreditosResponse creditos,
            String diferencia,
            String resultado,
            String semaforo,
            Long cruceBancarioId,
            LocalDate fechaPagoReal,
            LocalDate fechaPago,
            String origenFechaPago,
            String numeroLiquidacion5d,
            SumasResponse sumas) {}

    /**
     * {@code CreditosDeLaLiquidacion}: sus créditos cuando son más de uno, con su suma y la diferencia con lo esperado
     * (AP-296).
     */
    public record CreditosResponse(List<MovimientoResponse> movimientos, String suma, String diferencia) {}

    /** 200 de {@code GET /cortes/{id}/estado-cuenta}. */
    public record EstadoDeCuentaResponse(
            ResumenResponse resumen,
            List<LiquidacionResponse> liquidaciones,
            List<MovimientoResponse> creditosSinLiquidacion) {}
}
