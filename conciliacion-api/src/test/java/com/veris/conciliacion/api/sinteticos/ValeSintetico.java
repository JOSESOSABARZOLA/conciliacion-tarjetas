package com.veris.conciliacion.api.sinteticos;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Un registro de detalle (tipo 2) de la liquidación sintética de Diners. Las llaves son texto de dígitos sin ceros a
 * la izquierda: en el Excel van como número, como en los reales (AP-187).
 *
 * @param bloque número del bloque dentro de su archivo, desde 1
 * @param total total del vale ({@code EUT7VL}); siempre igual a {@code comision} más {@code valorPago} (DIN-14)
 * @param cuotas 0 en los corrientes; las del diferido en los de plan 3
 */
record ValeSintetico(
        GrupoDiners grupo,
        String marca,
        int bloque,
        String liquidacion,
        String lote,
        String voucher,
        String autorizacion,
        LocalDate fechaVale,
        BigDecimal total,
        BigDecimal comision,
        BigDecimal valorPago,
        int cuotas,
        boolean rechazado,
        CasoSintetico caso) {}
