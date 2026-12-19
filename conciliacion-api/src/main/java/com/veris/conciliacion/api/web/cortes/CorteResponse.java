package com.veris.conciliacion.api.web.cortes;

import java.time.LocalDate;

/**
 * Un corte de un banco, con sus insumos por conciliar y su última corrida (OPA-074; AP-192, cambio 3).
 * {@code valesDesde} y {@code valesHasta}: la fecha del vale más antiguo y la del más reciente, tal como constan en los
 * archivos; solo para mostrar (contrato 0.36.0-borrador; AP-442). Nulas si el corte no tiene vales.
 */
public record CorteResponse(
        long corteId,
        long bancoId,
        LocalDate fechaDesde,
        LocalDate fechaHasta,
        LocalDate valesDesde,
        LocalDate valesHasta,
        String estado,
        int insumosPorConciliar,
        Long ultimaCorridaId,
        String ultimaCorridaEstado) {}
