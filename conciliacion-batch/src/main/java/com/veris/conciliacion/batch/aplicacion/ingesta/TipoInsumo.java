package com.veris.conciliacion.batch.aplicacion.ingesta;

/** Qué es un archivo. Los valores son los del modelo ({@code archivos_ingestados.tipo}). */
public enum TipoInsumo {
    LIQUIDACION,
    PORTAL_COMPLEMENTO,
    ESTADO_CUENTA,
    PARTIDAS_ABIERTAS_ERP,
    FACTURAS_SRI;

    /** El estado de cuenta y el reporte de BC los interpreta el pack común, sin banco (DEC-058 p. 4; V002). */
    public boolean usaPackComun() {
        return this == ESTADO_CUENTA || this == PARTIDAS_ABIERTAS_ERP;
    }

    /** Todos llegan con su banco salvo el reporte del ERP; el estado de cuenta, con el banco receptor (AP-226). */
    public boolean llevaBanco() {
        return this != PARTIDAS_ABIERTAS_ERP;
    }
}
