package com.veris.conciliacion.batch.aplicacion.estadocuenta;

/** Lo que no se puede hacer con el estado de cuenta de un corte, con su motivo. */
public class EstadoDeCuentaNoValido extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /** Por qué. */
    public enum Motivo {
        CORTE_CERRADO,
        SIN_ESTADO_DE_CUENTA,
        CRUCE_NO_PROPUESTO,
        /** El crédito tiene otro monto y quien confirma no dijo por qué acepta la diferencia (AP-277). */
        JUSTIFICACION_OBLIGATORIA,
        /** La liquidación ya no tiene varias acreditaciones posibles: no hay nada que decidir (AP-296). */
        SIN_VARIAS_ACREDITACIONES,
        /** Lo elegido no son créditos posibles de la liquidación, o la liquidación no debía recibir nada (AP-296). */
        ACREDITACION_NO_VALIDA,
        /** Quien dice que ningún crédito es el pago no dijo por qué (AP-296). */
        MOTIVO_OBLIGATORIO,
        /** Quien confirma en bloque no declaró que revisó el estado de cuenta (RB-49; AP-372). */
        DECLARACION_OBLIGATORIA
    }

    private final Motivo motivo;

    public EstadoDeCuentaNoValido(Motivo motivo, String mensaje) {
        super(mensaje);
        this.motivo = motivo;
    }

    public Motivo motivo() {
        return motivo;
    }
}
