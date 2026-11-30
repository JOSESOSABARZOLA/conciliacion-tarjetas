package com.veris.conciliacion.core.pack;

import com.veris.conciliacion.core.pack.LayoutDelPack.CampoDelLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Un pack validado y compilado, inmutable (DOC-013 §3.1.6).
 *
 * <p>{@code config} es la serialización canónica de todo el pack: JSON con las claves ordenadas y sin comentarios.
 * Sobre ella se calcula la huella, y es lo que se guarda en {@code bank_packs.config}. Las vistas tipadas de cada
 * archivo (layouts, cruce, cálculos y contabilización) se añaden con las piezas que las usan.
 *
 * @param ref identidad del pack desplegado
 * @param ambito liquidador o común
 * @param modo borrador o producción
 * @param config contenido compilado, en JSON canónico
 */
public record BankPack(BankPackRef ref, AmbitoPack ambito, ModoPack modo, String config) {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String CARPETA_LAYOUTS = "layouts/";

    /** Los layouts del pack, en orden de ruta. El pack ya pasó el esquema: cada uno tiene su id, su rol y sus campos. */
    public List<LayoutDelPack> layouts() {
        List<LayoutDelPack> layouts = new ArrayList<>();
        for (Map.Entry<String, JsonNode> archivo :
                JSON.readTree(config).path("archivos").properties()) {
            if (archivo.getKey().startsWith(CARPETA_LAYOUTS)) {
                layouts.add(layout(archivo.getKey(), archivo.getValue()));
            }
        }
        return List.copyOf(layouts);
    }

    private static LayoutDelPack layout(String ruta, JsonNode arbol) {
        JsonNode layout = arbol.path("layout");
        RolLayout rol = RolLayout.de(Recorrido.texto(layout.path("rol")))
                .orElseThrow(() -> new IllegalStateException("El layout " + ruta + " no tiene un rol válido"));
        JsonNode patron = arbol.path("fuente").path("patron_nombre");
        List<CampoDelLayout> campos = new ArrayList<>();
        for (JsonNode campo : arbol.path("campos")) {
            campos.add(new CampoDelLayout(
                    Recorrido.texto(campo.path("origen")),
                    Recorrido.texto(campo.path("destino")),
                    Recorrido.texto(campo.path("tipo"))));
        }
        return new LayoutDelPack(
                ruta,
                Recorrido.texto(layout.path("id")),
                rol,
                patron.isString() ? Optional.of(patron.stringValue()) : Optional.empty(),
                campos);
    }
}
