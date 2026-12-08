package com.veris.conciliacion.api.web.cortes;

import com.veris.conciliacion.api.web.corridas.CorridaResumenResponse;
import java.time.LocalDate;
import java.util.List;

/**
 * Un corte con sus liquidaciones, lo que falta para cerrarlo y sus corridas ({@code getCortesX}, contrato
 * 0.20.0-borrador). {@code transitoria} y {@code transitoriaCero} van nulos mientras la cuenta transitoria no se calcule
 * (D-01); {@code numeroDiarioAx} va vacía hasta que se registre el documento del ERP (SCR-013).
 */
public record CorteDetalleResponse(
        long corteId,
        long bancoId,
        LocalDate fechaDesde,
        LocalDate fechaHasta,
        String estado,
        String estadoCorte,
        String transitoria,
        List<String> numeroDiarioAx,
        List<Liquidacion> liquidaciones,
        Checklist checklistCierre,
        Etapas etapas,
        List<CorridaResumenResponse> corridas) {

    public record Liquidacion(String numeroLiquidacion, LocalDate fechaCorte) {}

    public record Checklist(
            long erroresAbiertos,
            long debilesPendientes,
            long sobrantesSinExportar,
            boolean exportacionesContabilizadas,
            Boolean transitoriaCero,
            long valesEsperandoBanco) {}

    /** Las tres etapas del corte (contrato 0.21.0-borrador; AP-293, AP-296). */
    public record Etapas(
            boolean preparada,
            boolean bancoListo,
            int liquidacionesPorDecidir,
            int liquidacionesPorRevisar,
            boolean conciliada,
            long valesEsperandoBanco) {}
}
