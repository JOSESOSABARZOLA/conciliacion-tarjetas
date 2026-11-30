package com.veris.conciliacion.api.web.cortes;

import java.time.LocalDate;

/** Un corte de un banco, con sus insumos por conciliar y su última corrida (OPA-074; AP-192, cambio 3). */
public record CorteResponse(
        long corteId,
        long bancoId,
        LocalDate fechaDesde,
        LocalDate fechaHasta,
        String estado,
        int insumosPorConciliar,
        Long ultimaCorridaId,
        String ultimaCorridaEstado) {}
