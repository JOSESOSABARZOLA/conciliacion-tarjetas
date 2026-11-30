package com.veris.conciliacion.batch.aplicacion.exportacion;

/** Un archivo al ERP que no se puede generar, con el motivo que se le muestra a quien lo pide. */
public class ExportacionNoValida extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public ExportacionNoValida(String motivo) {
        super(motivo);
    }
}
