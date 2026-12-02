package com.veris.conciliacion.batch.aplicacion.parametros;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.TreeSet;
import tools.jackson.databind.JsonNode;

/**
 * Qué cambió entre dos configuraciones canónicas de un pack, archivo por archivo (SCR-018; AP-231). Los objetos se
 * comparan por clave y las listas por posición; cada cambio lleva su ruta como puntero JSON dentro del archivo.
 */
final class ComparadorDeConfig {

    /** Un cambio: {@code antes} es el valor de la versión de comparación y {@code despues}, el de esta. */
    record Cambio(String archivo, String ruta, String cambio, JsonNode antes, JsonNode despues) {}

    static final String AGREGADO = "AGREGADO";
    static final String QUITADO = "QUITADO";
    static final String CAMBIADO = "CAMBIADO";

    private ComparadorDeConfig() {}

    /** @param antes los archivos de la versión de comparación, por su ruta; {@code despues}, los de esta */
    static List<Cambio> comparar(JsonNode antes, JsonNode despues) {
        List<Cambio> cambios = new ArrayList<>();
        TreeSet<String> archivos = new TreeSet<>(antes.propertyNames());
        archivos.addAll(despues.propertyNames());
        for (String archivo : archivos) {
            comparar(archivo, "", antes.get(archivo), despues.get(archivo), cambios);
        }
        return cambios;
    }

    private static void comparar(String archivo, String ruta, JsonNode antes, JsonNode despues, List<Cambio> cambios) {
        if (antes == null) {
            cambios.add(new Cambio(archivo, ruta, AGREGADO, null, despues));
        } else if (despues == null) {
            cambios.add(new Cambio(archivo, ruta, QUITADO, antes, null));
        } else if (antes.isObject() && despues.isObject()) {
            TreeSet<String> claves = new TreeSet<>(antes.propertyNames());
            claves.addAll(despues.propertyNames());
            for (String clave : claves) {
                comparar(archivo, ruta + "/" + escapar(clave), antes.get(clave), despues.get(clave), cambios);
            }
        } else if (antes.isArray() && despues.isArray()) {
            for (int i = 0; i < Math.max(antes.size(), despues.size()); i++) {
                comparar(archivo, ruta + "/" + i, antes.get(i), despues.get(i), cambios);
            }
        } else if (!Objects.equals(antes, despues)) {
            cambios.add(new Cambio(archivo, ruta, CAMBIADO, antes, despues));
        }
    }

    /** RFC 6901: {@code ~} y {@code /} dentro de una clave. */
    private static String escapar(String clave) {
        return clave.replace("~", "~0").replace("/", "~1");
    }
}
