package com.veris.conciliacion.api.web.historico;

import java.time.LocalDate;
import java.time.OffsetDateTime;

/** Esquema {@code ElementoDelHistorico}. {@code depuradoAt} es nulo mientras no haya depuración (Q-59). */
public record ElementoDelHistoricoResponse(
        String tipo,
        long id,
        Long bancoId,
        Long corteId,
        LocalDate fecha,
        String estado,
        String resumen,
        OffsetDateTime depuradoAt) {}
