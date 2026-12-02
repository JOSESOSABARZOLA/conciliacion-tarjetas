package com.veris.conciliacion.api.web.tablero;

import java.time.LocalDate;
import java.util.List;

/**
 * El tablero por banco ({@code getDashboard}, OPA-004, del contrato 0.5.0-borrador).
 *
 * <p>Las alertas van vacías: el contrato aún no define su estructura y el modelo no las tiene (BDD-05, PMD-16). El
 * porcentaje de cruce va como texto con dos decimales, o nulo si el corte aún no tiene una corrida completada (AP-216).
 */
public record TableroResponse(List<Object> alertas, List<Tarjeta> tarjetas, List<Pendiente> trabajoPendiente) {

    /**
     * @param numeroDiarioAx el número del documento del ERP de la última exportación del corte; nulo hasta que se
     *     registre (SCR-013)
     */
    public record Tarjeta(
            long bancoId,
            String semaforo,
            String estadoCorte,
            LocalDate fechaDesde,
            LocalDate fechaHasta,
            long corteId,
            String pctCruce,
            long errores,
            long debiles,
            long sobrantes,
            String numeroDiarioAx) {}

    public record Pendiente(String tipo, long bancoId, long corteId, long cantidad) {}
}
