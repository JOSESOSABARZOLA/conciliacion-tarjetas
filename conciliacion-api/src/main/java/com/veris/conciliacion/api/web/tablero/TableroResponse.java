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
     * @param causaSemaforo por qué el semáforo no está en verde (0.40.0-borrador; AP-536); nula si lo está
     * @param valesDesde la fecha del vale más antiguo del corte, tal como consta en el archivo; solo para mostrar
     *     (AP-442). Nula si el corte no tiene vales
     * @param valesHasta la del vale más reciente, igual
     * @param numeroDiarioAx el número del documento del ERP de la última exportación del corte; nulo hasta que se
     *     registre (SCR-013)
     * @param estadoCuenta cómo van sus liquidaciones frente al estado de cuenta (contrato 0.19.0-borrador; AP-286);
     *     nulo si no hay ningún estado de cuenta cargado o el corte no tiene liquidaciones
     */
    public record Tarjeta(
            long bancoId,
            String semaforo,
            String causaSemaforo,
            String estadoCorte,
            LocalDate fechaDesde,
            LocalDate fechaHasta,
            LocalDate valesDesde,
            LocalDate valesHasta,
            long corteId,
            String pctCruce,
            long errores,
            long debiles,
            long sobrantes,
            String numeroDiarioAx,
            EstadoDeCuenta estadoCuenta) {}

    /** {@code EstadoDeCuentaDeLaTarjeta}: las liquidaciones, las conciliadas y cuántas hay de cada color. */
    public record EstadoDeCuenta(int liquidaciones, int conciliadas, Semaforo semaforo) {}

    public record Semaforo(int verde, int amarillo, int rojo, int gris) {}

    public record Pendiente(String tipo, long bancoId, long corteId, long cantidad) {}
}
