package com.veris.conciliacion.core.pack;

import com.networknt.schema.Error;
import com.networknt.schema.InputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;

/** V1: cada archivo cumple el JSON Schema de su tipo (DOC-013 §3.1.7). Los esquemas se compilan una sola vez. */
final class ValidadorEsquemas {

    private final Map<TipoArchivo, Schema> esquemas = new EnumMap<>(TipoArchivo.class);

    ValidadorEsquemas(EsquemasPack textos) {
        SchemaRegistry registro = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12);
        for (TipoArchivo tipo : TipoArchivo.values()) {
            String texto = textos.esquemas().get(tipo.esquema());
            try {
                esquemas.put(tipo, registro.getSchema(texto, InputFormat.JSON));
            } catch (RuntimeException e) {
                throw new IllegalArgumentException("El esquema " + tipo.esquema() + " no es válido", e);
            }
        }
    }

    /** Los incumplimientos del árbol frente al esquema de su tipo, con su ubicación como JSON Pointer. */
    List<Incumplimiento> validar(TipoArchivo tipo, JsonNode arbol) {
        return esquemas.get(tipo).validate(arbol).stream()
                .map(ValidadorEsquemas::incumplimiento)
                .toList();
    }

    private static Incumplimiento incumplimiento(Error error) {
        return new Incumplimiento(
                Recorrido.comoJsonPointer(error.getInstanceLocation().toString()), error.getMessage());
    }

    /** Un incumplimiento del esquema. */
    record Incumplimiento(String jsonPointer, String mensaje) {}
}
