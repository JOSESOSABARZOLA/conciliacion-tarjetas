package com.veris.conciliacion.core.pack;

import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.SortedMap;
import java.util.TreeMap;

/**
 * El contenido de un pack, tal como lo entrega quien lee la carpeta: el núcleo no accede a archivos (AP-186).
 *
 * @param ambito liquidador o común
 * @param carpeta nombre de la carpeta del pack; en un liquidador debe ser igual a {@code banco.id} (V2)
 * @param archivos texto de cada YAML, por su ruta relativa a la carpeta con {@code /} como separador, sin
 *     {@code samples/} ni {@code golden/}
 */
public record ContenidoPack(AmbitoPack ambito, String carpeta, SortedMap<String, String> archivos) {

    private static final String SUBIR = "..";

    public ContenidoPack {
        Objects.requireNonNull(ambito, "ambito");
        Objects.requireNonNull(carpeta, "carpeta");
        archivos = Collections.unmodifiableSortedMap(new TreeMap<>(archivos));
        archivos.keySet().forEach(ContenidoPack::comprobarRuta);
    }

    /** Crea el contenido a partir de un mapa cualquiera; las rutas quedan ordenadas. */
    public static ContenidoPack de(AmbitoPack ambito, String carpeta, Map<String, String> archivos) {
        return new ContenidoPack(ambito, carpeta, new TreeMap<>(archivos));
    }

    private static void comprobarRuta(String ruta) {
        boolean valida = !ruta.isBlank()
                && !ruta.startsWith("/")
                && !ruta.contains("\\")
                && Arrays.stream(ruta.split("/")).noneMatch(SUBIR::equals);
        if (!valida) {
            throw new IllegalArgumentException("Ruta no válida dentro del pack: " + ruta);
        }
    }
}
