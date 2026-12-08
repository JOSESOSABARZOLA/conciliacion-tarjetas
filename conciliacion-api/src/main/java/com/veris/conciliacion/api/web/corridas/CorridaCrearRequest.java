package com.veris.conciliacion.api.web.corridas;

import com.veris.conciliacion.batch.aplicacion.corrida.Etapa;
import jakarta.validation.constraints.NotNull;

/**
 * Lanzar la corrida de un banco y un corte (OPA-013).
 *
 * @param etapa {@code PREPARAR} o {@code CONCILIAR}; si falta, {@code CONCILIAR} (contrato 0.20.0-borrador; AP-293)
 */
public record CorridaCrearRequest(
        @NotNull Long bancoId, @NotNull Long corteId, Etapa etapa) {

    /** La etapa pedida, o la conciliación si no se pidió ninguna. */
    public Etapa etapaPedida() {
        return etapa == null ? Etapa.CONCILIAR : etapa;
    }
}
