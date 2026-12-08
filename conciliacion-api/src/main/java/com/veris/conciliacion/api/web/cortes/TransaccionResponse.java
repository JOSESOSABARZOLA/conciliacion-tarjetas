package com.veris.conciliacion.api.web.cortes;

/**
 * Una transacción del corte (OPA-022). Los textos son nulos si el archivo del liquidador no los trae; la comisión,
 * mientras ninguna corrida haya calculado el vale; el documento, mientras no se contabilice (contrato 0.8.0, D-01). El
 * {@code transaccionId} abre el detalle del vale (OPA-086; contrato 0.22.0-borrador, AP-302).
 */
public record TransaccionResponse(
        long transaccionId,
        String liquidacion,
        String voucher,
        String lote,
        String autorizacion,
        String marca,
        String valorBruto,
        String comision,
        String estado,
        String numeroDiarioAx) {}
