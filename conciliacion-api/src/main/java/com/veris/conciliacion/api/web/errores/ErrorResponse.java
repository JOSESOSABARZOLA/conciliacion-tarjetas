package com.veris.conciliacion.api.web.errores;

import java.util.List;

/**
 * Un error de la bandeja ({@code Error} del contrato 0.9.0-borrador). {@code valorAx} y {@code diferencia} solo llevan
 * valor cuando el error tiene una única cuenta por cobrar candidata (D-01). {@code causa} solo la lleva un error «Sin
 * registro» que sigue en la bandeja (AP-405). {@code valorParecido} y {@code diferenciaParecida}, solo uno con la causa
 * {@code VALOR_DISTINTO} (AP-536).
 */
public record ErrorResponse(
        long id,
        long transaccionId,
        String voucher,
        String lote,
        String autorizacion,
        String valorBanco,
        String valorAx,
        String diferencia,
        String valorParecido,
        String diferenciaParecida,
        String motivo,
        String causa,
        Diagnostico diagnostico,
        List<String> accionesDisponibles,
        String estado,
        Long corridaResolucionId,
        Asignado asignadoA) {

    public record Diagnostico(String quePaso, String porQue, String queHacer) {}

    /** A quién se asignó la investigación (AP-223). */
    public record Asignado(long id, String nombre) {}
}
