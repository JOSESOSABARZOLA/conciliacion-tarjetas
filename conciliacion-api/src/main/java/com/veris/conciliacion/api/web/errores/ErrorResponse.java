package com.veris.conciliacion.api.web.errores;

import java.util.List;

/**
 * Un error de la bandeja ({@code Error} del contrato). {@code valorAx} y {@code diferencia} solo llevan valor cuando el
 * error tiene una única cuenta por cobrar candidata; {@code queHacer}, {@code corridaResolucionId} y
 * {@code asignadoA} van nulos: el texto no está redactado, no hay reproceso ni asignación todavía.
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
        String motivo,
        Diagnostico diagnostico,
        List<String> accionesDisponibles,
        String estado,
        Long corridaResolucionId,
        Object asignadoA) {

    public record Diagnostico(String quePaso, String porQue, String queHacer) {}
}
