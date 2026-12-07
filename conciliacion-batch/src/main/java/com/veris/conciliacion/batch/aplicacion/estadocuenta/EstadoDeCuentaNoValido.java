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
        JUSTIFICACION_OBLIGATORIA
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
