package com.veris.conciliacion.api.web.cruces;

import com.veris.conciliacion.api.web.errores.RastroDeErrorResponse.CuentaPorCobrarDelRastro;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/** Las respuestas de los cruces propuestos (contrato 0.14.0-borrador, AP-264; 0.24.0-borrador, AP-312). */
public final class CrucePropuestoResponses {

    private CrucePropuestoResponses() {}

    /** {@code ValeDelCruce}. */
    public record ValeResponse(
            long transaccionId,
            String liquidacion,
            String lote,
            String voucher,
            String autorizacion,
            LocalDate fecha,
            String valor) {}

    /** {@code CuentaPorCobrarDelCruce}. */
    public record CuentaPorCobrarResponse(
            long partidaId,
            String lote,
            String voucher,
            String autorizacion,
            LocalDate fecha,
            String valor,
            String asiento,
            String perfil) {}

    /** {@code CrucePropuesto}. */
    public record CrucePropuestoResponse(
            long matchId,
            String estado,
            String regla,
            ValeResponse vale,
            CuentaPorCobrarResponse cuentaPorCobrar,
            List<String> noCoinciden,
            int candidatasAlternas,
            boolean porImporte,
            List<CuentaPorCobrarDelRastro> otrasDelLoteYVoucher,
            String observacion) {}

    /** {@code CandidataDeCruce}. */
    public record CandidataResponse(
            CuentaPorCobrarResponse cuentaPorCobrar, boolean propuesta, List<String> noCoinciden) {}

    /** 200 de {@code GET /matches/{id}/candidatas}. */
    public record CandidatasResponse(List<CandidataResponse> candidatas) {}

    /** 200 de {@code POST /matches/{id}/confirmar}. */
    public record MatchConfirmadoResponse(String estado, String confirmadoPor, OffsetDateTime confirmadoAt) {}

    /** 200 de {@code POST /matches/{id}/rechazar}. */
    public record MatchRechazadoResponse(String estado) {}

    /** Un cruce confirmado del lote. */
    public record ConfirmadoDelLoteResponse(long matchId, String estado) {}

    /** Un cruce del lote que no se confirmó, con su motivo. */
    public record RechazadoDelLoteResponse(long matchId, String quePaso, String porQue) {}

    /** 200 de {@code POST /matches/confirmar-lote}. */
    public record MatchLoteResponse(
            List<ConfirmadoDelLoteResponse> confirmados, List<RechazadoDelLoteResponse> rechazados) {}
}
