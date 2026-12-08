package com.veris.conciliacion.batch.aplicacion.corrida;

/** Una corrida que no se puede lanzar, con su motivo y el texto que se le muestra a quien la lanza. */
public class LanzamientoNoValido extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /** Por qué no se puede: la API lo traduce al código de error del contrato. */
    public enum Motivo {
        BANCO_DESCONOCIDO,
        SIN_PACK,
        CORTE_DE_OTRO_BANCO,
        CORTE_NO_ABIERTO,
        SIN_INSUMOS,
        /** Un insumo se validó con un pack que ya no está desplegado y no se puede volver a validar (AP-282). */
        INSUMO_CON_OTRO_PACK,
        SIN_REPORTE_ERP,
        SIN_CONCILIACION_PREVIA,
        SIN_ERRORES_ABIERTOS,
        /** La conciliación necesita el corte preparado: sin archivos validados por preparar (AP-293). */
        CORTE_SIN_PREPARAR,
        /** Alguna liquidación del corte espera una decisión frente al estado de cuenta (AP-293, D-O1). */
        BANCO_PENDIENTE
    }

    private final Motivo motivo;

    public LanzamientoNoValido(Motivo motivo, String mensaje) {
        super(mensaje);
        this.motivo = motivo;
    }

    public Motivo motivo() {
        return motivo;
    }
}
