package com.veris.conciliacion.core.calculation;

/** Lo que se calcula de un vale, con el campo canónico que lo trae cuando viene en el archivo (DOC-013 §3.3.2). */
public enum ConceptoDeCalculo {
    COMISION("comision"),
    IVA("iva"),
    RENTA("retencion_renta");

    private final String campo;

    ConceptoDeCalculo(String campo) {
        this.campo = campo;
    }

    public String campo() {
        return campo;
    }
}
