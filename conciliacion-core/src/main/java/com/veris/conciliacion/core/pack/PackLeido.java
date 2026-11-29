package com.veris.conciliacion.core.pack;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.MissingNode;

/**
 * Un pack ya leído: el árbol de cada archivo con su tipo, por ruta. Uso interno del cargador; los árboles no salen
 * del paquete.
 */
record PackLeido(ContenidoPack contenido, Map<String, TipoArchivo> tipos, Map<String, JsonNode> arboles) {

    /** La ruta del pack relativa a {@code config/}. */
    static String prefijo(ContenidoPack contenido) {
        return contenido.ambito() == AmbitoPack.COMUN ? "common/" : "banks/" + contenido.carpeta() + "/";
    }

    /** El primer archivo de un tipo, con su ruta. */
    Optional<Map.Entry<String, JsonNode>> unico(TipoArchivo tipo) {
        return de(tipo).stream().findFirst();
    }

    /** El árbol del primer archivo de un tipo, o un nodo ausente si no hay ninguno. */
    JsonNode arbol(TipoArchivo tipo) {
        return unico(tipo).map(Map.Entry::getValue).orElse(MissingNode.getInstance());
    }

    /** Todos los archivos de un tipo, con su ruta, en orden de ruta. */
    List<Map.Entry<String, JsonNode>> de(TipoArchivo tipo) {
        return arboles.entrySet().stream()
                .filter(e -> tipos.get(e.getKey()) == tipo)
                .sorted(Map.Entry.comparingByKey())
                .toList();
    }
}
