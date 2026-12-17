package com.veris.conciliacion.api.integracion.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.veris.conciliacion.api.integracion.BaseDeDatosDePrueba;
import com.veris.conciliacion.api.integracion.ConfiguracionDePrueba;
import com.veris.conciliacion.api.integracion.ingesta.ArchivosSinteticos;
import com.veris.conciliacion.api.sinteticos.GeneradorDeSinteticos;
import com.veris.conciliacion.batch.aplicacion.catalogos.CatalogoQueryService;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioService;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Los archivos rechazados de una entrega se dicen al cargarla y en su corte (AP-407). La entrega sintética descuadrada
 * trae DC e IDMC rechazados e ID válido: antes se respondía «validado» sin más.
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
@DisplayName("Aviso de los archivos rechazados de una entrega (HU-003; AP-407)")
class ArchivosRechazadosDeLaEntregaTest {

    /** Cómo terminan los nombres de los Excel que la entrega descuadrada trae con un bloque que no cuadra. */
    private static final String DC = "_DC.XLS";

    private static final String IDMC = "_IDMC.XLS";

    @DynamicPropertySource
    static void baseDeDatos(DynamicPropertyRegistry registro) {
        BaseDeDatosDePrueba.registrar(registro);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private UsuarioService usuarios;

    @Autowired
    private CatalogoQueryService catalogos;

    @Autowired
    private JdbcTemplate jdbc;

    @TempDir
    private Path salida;

    @Test
    @DisplayName(
            "CP-003-03-3 Una entrega con archivos rechazados se acepta y dice cuáles no entraron, con su motivo; el"
                    + " corte los muestra y deja de mostrarlos al anularlos")
    void entregaConRechazados() throws Exception {
        cargar(sinteticos().variante(), Optional.empty())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.estado").value("VALIDADO"))
                .andExpect(jsonPath("$.rechazados[*].nombre").value(containsInAnyOrder(endsWith(DC), endsWith(IDMC))))
                .andExpect(jsonPath("$.rechazados[*].motivo").value(everyItem(containsString("no cuadra"))));
        long zip = ultimaEntrega();
        long corte = corteDe(zip);

        corte(corte)
                .andExpect(jsonPath("$.archivosRechazados[*].nombre")
                        .value(containsInAnyOrder(endsWith(DC), endsWith(IDMC))))
                .andExpect(jsonPath("$.archivosRechazados[*].motivo").value(everyItem(containsString("no cuadra"))));

        for (long rechazado : rechazadosDe(zip)) {
            mvc.perform(post("/api/v1/archivos/" + rechazado + "/anular")
                            .with(UsuariosDePrueba.sesion(usuarios, "ANALISTA"))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"motivo\": \"Se pidió otro al liquidador\"}"))
                    .andExpect(status().isOk());
        }
        corte(corte).andExpect(jsonPath("$.archivosRechazados").value(hasSize(0)));
    }

    @Test
    @DisplayName("CP-003-03-4 Una entrega sin rechazados no avisa de nada, ni al cargarla ni en su corte")
    void entregaSinRechazados() throws Exception {
        cargar(sinteticos().entrega(), Optional.empty())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.rechazados").value(hasSize(0)));

        corte(corteDe(ultimaEntrega()))
                .andExpect(jsonPath("$.archivosRechazados").value(hasSize(0)));
    }

    @Test
    @DisplayName("CP-003-03-5 Un archivo ya rechazado que vuelve a llegar en otro ZIP no entra: también se dice")
    void rechazadoQueVuelveALlegar() throws Exception {
        Path variante = sinteticos().variante();
        cargar(variante, Optional.empty()).andExpect(status().isCreated());

        cargar(soloLosQueTerminanEn(variante, List.of(DC, IDMC)), Optional.empty())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("RECHAZADO"))
                .andExpect(jsonPath("$.rechazados[*].nombre").value(containsInAnyOrder(endsWith(DC), endsWith(IDMC))));
    }

    @Test
    @DisplayName(
            "CP-003-03-6 En un proceso de varios ZIP, el rechazado entero también cuenta en el corte del proceso, con"
                    + " sus archivos y no con el ZIP; el corte de otra semana no lo muestra")
    void enUnProcesoDeVariosZip() throws Exception {
        Optional<UUID> proceso = Optional.of(UUID.randomUUID());
        cargar(sinteticos().entrega(), proceso).andExpect(status().isCreated());
        long corte = corteDe(ultimaEntrega());
        cargar(soloLosQueTerminanEn(sinteticos().variante(), List.of(DC)), proceso)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("RECHAZADO"))
                .andExpect(jsonPath("$.rechazados[*].nombre").value(containsInAnyOrder(endsWith(DC))));
        cargar(sinteticos().entrega(), Optional.empty()).andExpect(status().isCreated());
        long otro = corteDe(ultimaEntrega());

        assertThat(otro).isNotEqualTo(corte);
        corte(corte).andExpect(jsonPath("$.archivosRechazados[*].nombre").value(containsInAnyOrder(endsWith(DC))));
        corte(otro).andExpect(jsonPath("$.archivosRechazados").value(hasSize(0)));
    }

    /** Los archivos sintéticos de una semana que no usa ninguna otra prueba. */
    private GeneradorDeSinteticos.Resultado sinteticos() {
        return GeneradorDeSinteticos.generar(
                Path.of(ConfiguracionDePrueba.RUTA_PACKS),
                salida,
                ArchivosSinteticos.nuevoCorte(),
                ArchivosSinteticos.nuevaSemilla());
    }

    private ResultActions cargar(Path entrega, Optional<UUID> proceso) throws Exception {
        return cargar(Files.readAllBytes(entrega), proceso);
    }

    private ResultActions cargar(byte[] entrega, Optional<UUID> proceso) throws Exception {
        var peticion = multipart("/api/v1/archivos")
                .file(new MockMultipartFile(
                        "archivo", "entrega.zip", MediaType.APPLICATION_OCTET_STREAM_VALUE, entrega))
                .param("tipo", "LIQUIDACION")
                .param("bancoId", Long.toString(catalogos.idDeBanco("diners").orElseThrow()))
                .with(UsuariosDePrueba.sesion(usuarios, "ANALISTA"))
                .with(csrf());
        proceso.ifPresent(uno -> peticion.param("proceso", uno.toString()));
        return mvc.perform(peticion);
    }

    private ResultActions corte(long corteId) throws Exception {
        return mvc.perform(get("/api/v1/cortes/" + corteId).with(UsuariosDePrueba.sesion(usuarios, "ANALISTA")))
                .andExpect(status().isOk());
    }

    /** El último ZIP con archivos registrados: el de la carga que se acaba de hacer. */
    private long ultimaEntrega() {
        return jdbc.queryForObject("SELECT max(archivo_padre_id) FROM archivos_ingestados", Long.class);
    }

    private long corteDe(long zip) {
        return jdbc.queryForObject(
                "SELECT DISTINCT CAST(metadatos ->> 'corte_id' AS bigint) FROM archivos_ingestados"
                        + " WHERE archivo_padre_id = ? AND estado = 'VALIDADO'",
                Long.class,
                zip);
    }

    private List<Long> rechazadosDe(long zip) {
        return jdbc.queryForList(
                "SELECT id FROM archivos_ingestados WHERE archivo_padre_id = ? AND estado = 'RECHAZADO'",
                Long.class,
                zip);
    }

    /** Otro ZIP, con solo los Excel del original cuyo nombre termina así. */
    private static byte[] soloLosQueTerminanEn(Path original, List<String> finales) throws IOException {
        ByteArrayOutputStream destino = new ByteArrayOutputStream();
        try (ZipInputStream entrada = new ZipInputStream(new ByteArrayInputStream(Files.readAllBytes(original)));
                ZipOutputStream otro = new ZipOutputStream(destino)) {
            for (ZipEntry uno = entrada.getNextEntry(); uno != null; uno = entrada.getNextEntry()) {
                String nombre = uno.getName();
                if (finales.stream().anyMatch(nombre::endsWith)) {
                    otro.putNextEntry(new ZipEntry(nombre));
                    entrada.transferTo(otro);
                    otro.closeEntry();
                }
            }
        }
        return destino.toByteArray();
    }
}
