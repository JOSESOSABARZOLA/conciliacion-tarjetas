package com.veris.conciliacion.api.integracion.modelo;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * V005 lleva el script oficial de Spring Batch sin cambios (DEC-013 §2.6). Si la versión de Spring Batch del BOM
 * cambia y su script con ella, esta prueba falla: hace falta una migración nueva, nunca editar V005.
 */
@Tag("integracion")
@DisplayName("Esquema de Spring Batch en V005 (DEC-013 §2.6)")
class EsquemaSpringBatchTest {

    private static final String INICIO = "-- >>> inicio del script oficial de Spring Batch\n";
    private static final String FIN = "-- <<< fin del script oficial de Spring Batch";

    @Test
    @DisplayName("DEC-013 §2.6 V005 contiene exactamente el script oficial de la versión de Spring Batch en uso")
    void v005EsElScriptOficial() throws IOException {
        String migracion = leer("db/migration/V005__spring_batch.sql");
        String copiado = migracion.substring(migracion.indexOf(INICIO) + INICIO.length(), migracion.indexOf(FIN));

        assertThat(copiado).isEqualTo(leer("org/springframework/batch/core/schema-postgresql.sql"));
    }

    private static String leer(String recurso) throws IOException {
        try (InputStream entrada = EsquemaSpringBatchTest.class.getClassLoader().getResourceAsStream(recurso)) {
            assertThat(entrada).as(recurso).isNotNull();
            return new String(entrada.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
