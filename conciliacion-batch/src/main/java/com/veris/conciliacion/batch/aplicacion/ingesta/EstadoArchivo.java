package com.veris.conciliacion.batch.aplicacion.ingesta;

import com.veris.conciliacion.core.comun.TransicionInvalida;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/** Estados de un archivo ingresado (EST-01) y sus transiciones permitidas. Los valores son los del modelo. */
public enum EstadoArchivo {
    RECIBIDO,
    VALIDADO,
    RECHAZADO,
    PROCESANDO,
    PROCESADO,
    ERROR_PROCESO,
    ANULADO;

    private static final Map<EstadoArchivo, Set<EstadoArchivo>> SIGUIENTES = Map.of(
            RECIBIDO, EnumSet.of(VALIDADO, RECHAZADO),
            VALIDADO, EnumSet.of(PROCESANDO, ANULADO),
            RECHAZADO, EnumSet.of(ANULADO),
            PROCESANDO, EnumSet.of(PROCESADO, ERROR_PROCESO),
            PROCESADO, EnumSet.of(ANULADO),
            ERROR_PROCESO, EnumSet.of(PROCESANDO, ANULADO),
            ANULADO, EnumSet.noneOf(EstadoArchivo.class));

    /**
     * @throws TransicionInvalida si no se puede pasar de este estado al pedido
     */
    public EstadoArchivo pasarA(EstadoArchivo siguiente) {
        if (!SIGUIENTES.get(this).contains(siguiente)) {
            throw new TransicionInvalida("archivo", this, siguiente);
        }
        return siguiente;
    }
}
