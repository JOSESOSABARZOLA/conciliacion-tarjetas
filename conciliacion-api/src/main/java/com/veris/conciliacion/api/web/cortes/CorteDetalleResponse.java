package com.veris.conciliacion.api.web.cortes;

import com.veris.conciliacion.api.web.archivos.ArchivoRechazadoResponse;
import com.veris.conciliacion.api.web.corridas.CorridaResumenResponse;
import java.time.LocalDate;
import java.util.List;

/**
 * Un corte con sus liquidaciones, lo que falta para cerrarlo y sus corridas ({@code getCortesX}, contrato
 * 0.20.0-borrador). {@code transitoria} y {@code transitoriaCero} van nulos mientras la cuenta transitoria no se calcule
 * (D-01); {@code numeroDiarioAx} va vacía hasta que se registre el documento del ERP (SCR-013).
 * {@code archivosRechazados} son los de sus entregas que no entraron: con alguno, el corte está incompleto (contrato
 * 0.35.0-borrador; AP-407). {@code valesDesde} y {@code valesHasta}: la fecha del vale más antiguo y la del más
 * reciente, tal como constan en los archivos; solo para mostrar (contrato 0.36.0-borrador; AP-442).
 */
public record CorteDetalleResponse(
        long corteId,
        long bancoId,
        LocalDate fechaDesde,
        LocalDate fechaHasta,
        LocalDate valesDesde,
        LocalDate valesHasta,
        String estado,
        String estadoCorte,
        String transitoria,
        List<String> numeroDiarioAx,
        List<Liquidacion> liquidaciones,
        Checklist checklistCierre,
        Etapas etapas,
        List<CorridaResumenResponse> corridas,
        List<ArchivoRechazadoResponse> archivosRechazados) {

    public record Liquidacion(String numeroLiquidacion, LocalDate fechaCorte) {}

    /**
     * Lo que falta para cerrar el corte, contado ahora (AP-327). {@code montoErroresAbiertos} es lo que suman los vales
     * de los errores abiertos, con el criterio de la bandeja (contrato 0.29.0-borrador; AP-375).
     */
    public record Checklist(
            long erroresAbiertos,
            String montoErroresAbiertos,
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
