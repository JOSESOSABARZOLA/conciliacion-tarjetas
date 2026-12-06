package com.veris.conciliacion.batch.aplicacion.cruce;

/** Lo que una persona pide hacer con un cruce propuesto y no se puede (HU-020; AP-264). */
public class CruceNoValido extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /** Por qué. */
    public enum Motivo {
        CORTE_CERRADO,
        CRUCE_NO_PROPUESTO,
        CANDIDATA_NO_VALIDA,
        CANDIDATA_OCUPADA,
        LOTE_CON_CANDIDATOS_ALTERNOS
    }

    private final Motivo motivo;

    public CruceNoValido(Motivo motivo, String mensaje) {
        super(mensaje);
        this.motivo = motivo;
    }

    public Motivo motivo() {
        return motivo;
    }
}
