package com.veris.conciliacion.api.sinteticos;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Una partida abierta sintética del reporte de cuentas por cobrar de BC. Las llaves son texto: en BC pueden llevar
 * ceros a la izquierda.
 */
record PartidaBcSintetica(
        String lote,
        String voucher,
        String autorizacion,
        String asiento,
        String perfil,
        BigDecimal importe,
        LocalDate fechaVencimiento,
        String marca,
        String cuenta,
        String documento,
        CasoSintetico caso) {}
