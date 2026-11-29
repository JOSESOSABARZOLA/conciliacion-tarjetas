package com.veris.conciliacion.core.pack;

import java.util.Arrays;
import java.util.Map;

/**
 * Los esquemas JSON de {@code config/schema/}, por nombre de archivo, tal como los entrega quien lee la carpeta.
 * Tienen que estar todos: sin uno, ningún pack se puede validar.
 */
public record EsquemasPack(Map<String, String> esquemas) {

    public EsquemasPack {
        esquemas = Map.copyOf(esquemas);
        for (TipoArchivo tipo : TipoArchivo.values()) {
            if (!esquemas.containsKey(tipo.esquema())) {
                throw new IllegalArgumentException("Falta el esquema " + tipo.esquema() + " en config/schema/");
            }
        }
    }

    /** Los nombres de archivo de todos los esquemas que se necesitan. */
    public static String[] nombresRequeridos() {
        return Arrays.stream(TipoArchivo.values()).map(TipoArchivo::esquema).toArray(String[]::new);
    }
}
