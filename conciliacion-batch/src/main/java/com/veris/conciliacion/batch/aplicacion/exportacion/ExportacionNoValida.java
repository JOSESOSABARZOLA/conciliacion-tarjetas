package com.veris.conciliacion.batch.aplicacion.exportacion;

/** Un archivo al ERP que no se puede generar o entregar, con su motivo y el texto que se le muestra a quien lo pide. */
public class ExportacionNoValida extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /** Por qué no se puede: la API lo traduce al código de error del contrato. */
    public enum Motivo {
        CORTE_INEXISTENTE,
        EXPORTACION_INEXISTENTE,
        PLANTILLA_NO_SOPORTADA,
        SIN_PACK,
        CORTE_NO_ABIERTO,
        CORRIDA_EN_CURSO,
        SIN_CORRIDA_COMPLETADA,
        CORRIDA_NO_CUADRA,
        ERRORES_ABIERTOS,
        NADA_POR_EXPORTAR,
        ARCHIVO_NO_VALIDO,
        TRANSICION_NO_PERMITIDA,
        /** Alguna liquidación del corte espera una decisión frente al estado de cuenta (AP-293, D-O1). */
        BANCO_PENDIENTE,
        /** Algún cruce propuesto del corte espera que una persona lo confirme o lo rechace (AP-401). */
        CRUCES_POR_CONFIRMAR
    }

    private final Motivo motivo;

    public ExportacionNoValida(Motivo motivo, String mensaje) {
        super(mensaje);
        this.motivo = motivo;
    }

    public Motivo motivo() {
        return motivo;
    }
}
