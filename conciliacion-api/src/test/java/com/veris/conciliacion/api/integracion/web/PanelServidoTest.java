package com.veris.conciliacion.api.integracion.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.veris.conciliacion.api.integracion.BaseDeDatosDePrueba;
import com.veris.conciliacion.api.integracion.ConfiguracionDePrueba;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * El panel compilado lo sirve la propia aplicación (DEC-075, punto 4; RNF-068): sus archivos son públicos, cualquier
 * ruta de pantalla devuelve el índice y la API sigue detrás de la sesión.
 */
@Tag("integracion")
@SpringBootTest(
        properties = {
            ConfiguracionDePrueba.ALMACEN,
            ConfiguracionDePrueba.PACKS_RUTA,
            ConfiguracionDePrueba.PACKS_COMMIT,
            ConfiguracionDePrueba.ENTRADA_TAMANO,
            ConfiguracionDePrueba.ENTRADA_FILAS,
            ConfiguracionDePrueba.ENTRADA_MIEMBROS,
            ConfiguracionDePrueba.ENTRADA_DESCOMPRIMIDO,
            ConfiguracionDePrueba.ENTRADA_RELACION,
            ConfiguracionDePrueba.CORRIDA_BLOQUE
        })
@AutoConfigureMockMvc
@DisplayName("El panel servido por la aplicación (DEC-075)")
class PanelServidoTest {

    private static final String INDICE = "<!doctype html><meta charset=\"utf-8\"><title>panel sintetico</title>";
    private static final String SCRIPT = "console.log('panel sintetico');";

    @DynamicPropertySource
    static void propiedades(DynamicPropertyRegistry registro) {
        BaseDeDatosDePrueba.registrar(registro);
        registro.add("conciliacion.panel.ruta", PanelServidoTest::panelSintetico);
    }

    private static String panelSintetico() {
        try {
            Path carpeta = Files.createTempDirectory("panel-");
            Files.writeString(carpeta.resolve("index.html"), INDICE, StandardCharsets.UTF_8);
            Files.writeString(carpeta.resolve("main-ABC123.js"), SCRIPT, StandardCharsets.UTF_8);
            return carpeta.toString();
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    @Autowired
    private MockMvc mvc;

    @Test
    @DisplayName("CP-RNF068-1 La raíz y el índice devuelven el panel sin sesión, sin guardarlo en caché")
    void raiz() throws Exception {
        mvc.perform(get("/")).andExpect(status().isOk()).andExpect(forwardedUrl("/index.html"));
        mvc.perform(get("/index.html"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(content().string(INDICE))
                .andExpect(header().string("Cache-Control", Matchers.containsString("no-cache")));
    }

    @Test
    @DisplayName("CP-RNF068-2 Un archivo del panel que existe se devuelve tal cual")
    void archivo() throws Exception {
        mvc.perform(get("/main-ABC123.js"))
                .andExpect(status().isOk())
                .andExpect(content().string(SCRIPT));
    }

    @Test
    @DisplayName("CP-RNF068-3 Una ruta de pantalla, al recargar o abrir un enlace, devuelve el índice del panel")
    void rutaDePantalla() throws Exception {
        mvc.perform(get("/cortes/12/espacio"))
                .andExpect(status().isOk())
                .andExpect(content().string(INDICE));
    }

    @Test
    @DisplayName(
            "CP-RNF068-4 La API sigue detrás de la sesión y una ruta de la API inexistente nunca devuelve el panel")
    void apiProtegida() throws Exception {
        mvc.perform(get("/api/v1/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.codigo").value("SESION_REQUERIDA"));
        mvc.perform(get("/api/v1/no-existe"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().string(Matchers.not(Matchers.containsString("panel sintetico"))));
    }

    @Test
    @DisplayName("CP-RNF068-5 Solo las lecturas del panel son públicas: un POST fuera de la API no se acepta")
    void soloLecturas() throws Exception {
        mvc.perform(post("/index.html")).andExpect(status().is4xxClientError());
    }
}
