package com.veris.conciliacion.batch.aplicacion.parametros;

import com.veris.conciliacion.core.pack.BankPack;
import com.veris.conciliacion.core.pack.PackValidationError;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * V8: cada {@code parser_plugin} que declara un layout existe (DOC-013 §3.1.7). Se comprueba al desplegar, porque
 * los plugins viven en {@code conciliacion-batch}. Todavía no hay ninguno: llegan con su registro (TSK-013), y hasta
 * entonces un layout que declara un plugin deshabilita su pack.
 */
final class ComprobacionDePlugins {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String LAYOUTS = "layouts/";

    private final Set<String> disponibles;

    ComprobacionDePlugins(Set<String> disponibles) {
        this.disponibles = Set.copyOf(disponibles);
    }

    /** Los plugins sin implementación que declara el pack, uno por layout. */
    List<PackValidationError> inexistentes(BankPack pack) {
        List<PackValidationError> errores = new ArrayList<>();
        JsonNode archivos = JSON.readTree(pack.config()).path("archivos");
        for (Map.Entry<String, JsonNode> archivo : archivos.properties()) {
            JsonNode plugin = archivo.getValue().path("archivo").path("parser_plugin");
            if (archivo.getKey().startsWith(LAYOUTS)
                    && plugin.isString()
                    && !disponibles.contains(plugin.stringValue())) {
                errores.add(new PackValidationError(
                        "banks/" + pack.ref().bancoId() + "/" + archivo.getKey(),
                        "/archivo/parser_plugin",
                        "V8",
                        "El plugin de parser '" + plugin.stringValue() + "' no existe en conciliacion-batch",
                        true));
            }
        }
        return errores;
    }
}
