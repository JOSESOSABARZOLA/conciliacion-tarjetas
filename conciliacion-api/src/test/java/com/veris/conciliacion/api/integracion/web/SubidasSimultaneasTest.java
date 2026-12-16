package com.veris.conciliacion.api.integracion.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.veris.conciliacion.api.integracion.BaseDeDatosDePrueba;
import com.veris.conciliacion.api.integracion.ConfiguracionDePrueba;
import com.veris.conciliacion.api.integracion.ingesta.ArchivosSinteticos;
import com.veris.conciliacion.api.sinteticos.GeneradorDeSinteticos;
import com.veris.conciliacion.batch.aplicacion.ingesta.EntradaArchivo;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaService;
import com.veris.conciliacion.batch.aplicacion.ingesta.OrigenArchivo;
import com.veris.conciliacion.batch.aplicacion.ingesta.ResultadoRecepcion;
import com.veris.conciliacion.batch.aplicacion.ingesta.TipoInsumo;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioService;
import java.io.ByteArrayInputStream;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Subidas a la vez (HV-09, HV-10; AP-358), sobre PostgreSQL 18.7 real. Antes del arreglo, un reporte de BC subido
 * mientras otro se cargaba respondía 500 y quedaba registrado sin cargar, y la misma entrega recibida dos veces a la
 * vez podía dar un 500 en lugar de un repetido. Datos sintéticos.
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
@DisplayName("Subidas a la vez (HV-09, HV-10)")
class SubidasSimultaneasTest {

    private static final int A_LA_VEZ = 8;

    @DynamicPropertySource
    static void baseDeDatos(DynamicPropertyRegistry registro) {
        BaseDeDatosDePrueba.registrar(registro);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private UsuarioService usuarios;

    @Autowired
    private UsuarioQueryService usuariosConsulta;

    @Autowired
    private IngestaService ingesta;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("CP-011-01-5 Un reporte de BC subido mientras otro se carga responde 409 CARGA_EN_CURSO y no se"
            + " registra; subido después, se carga")
    void reporteMientrasOtroSeCarga() throws Exception {
        byte[] reporte = GeneradorDeSinteticos.reporteBcDeLaEntrega(
                Path.of(ConfiguracionDePrueba.RUTA_PACKS),
                LocalDate.of(2026, 11, 24),
                ArchivosSinteticos.nuevaSemilla());
        String nombre = "reporte-mientras-otro-" + System.nanoTime() + ".xlsx";
        CountDownLatch tomado = new CountDownLatch(1);
        CountDownLatch soltar = new CountDownLatch(1);
        CompletableFuture<Object> otraCarga = CompletableFuture.supplyAsync(() -> ingesta.conLaCargaDelReporte(() -> {
            tomado.countDown();
            try {
                return soltar.await(1, TimeUnit.MINUTES);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }));
        try {
            assertThat(tomado.await(1, TimeUnit.MINUTES)).isTrue();

            mvc.perform(subida(nombre, reporte))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.codigo").value("CARGA_EN_CURSO"));
            assertThat(registrados(nombre)).as("no se registró nada").isZero();
        } finally {
            soltar.countDown();
            otraCarga.get(1, TimeUnit.MINUTES);
        }

        mvc.perform(subida(nombre, reporte))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.estado").value("PROCESADO"));
        assertThat(registrados(nombre)).isEqualTo(1);
    }

    @RepeatedTest(3)
    @DisplayName(
            "CP-002-03-3 El mismo archivo recibido varias veces a la vez: uno se registra y los demás son repetidos")
    void mismoArchivoALaVez() throws Exception {
        byte[] contenido = GeneradorDeSinteticos.reporteBcDeLaEntrega(
                Path.of(ConfiguracionDePrueba.RUTA_PACKS),
                LocalDate.of(2026, 11, 24),
                ArchivosSinteticos.nuevaSemilla());
        long usuario = usuariosConsulta.idDelSistema();
        CyclicBarrier salida = new CyclicBarrier(A_LA_VEZ);
        List<ResultadoRecepcion> resultados = new ArrayList<>();
        try (ExecutorService hilos = Executors.newFixedThreadPool(A_LA_VEZ)) {
            List<CompletableFuture<ResultadoRecepcion>> recepciones = new ArrayList<>();
            for (int i = 0; i < A_LA_VEZ; i++) {
                recepciones.add(CompletableFuture.supplyAsync(
                        () -> {
                            try {
                                salida.await();
                            } catch (Exception e) {
                                throw new IllegalStateException(e);
                            }
                            return ingesta.recibir(new EntradaArchivo(
                                    "mismo.xlsx",
                                    OrigenArchivo.CARGA_MANUAL,
                                    TipoInsumo.PARTIDAS_ABIERTAS_ERP,
                                    null,
                                    usuario,
                                    new ByteArrayInputStream(contenido),
                                    Optional.empty()));
                        },
                        hilos));
            }
            for (CompletableFuture<ResultadoRecepcion> recepcion : recepciones) {
                resultados.add(recepcion.get(1, TimeUnit.MINUTES));
            }
        }

        List<ResultadoRecepcion.Recibido> recibidos = resultados.stream()
                .filter(ResultadoRecepcion.Recibido.class::isInstance)
                .map(ResultadoRecepcion.Recibido.class::cast)
                .toList();
        assertThat(recibidos).as("uno solo se registra").hasSize(1);
        assertThat(resultados)
                .filteredOn(resultado -> !(resultado instanceof ResultadoRecepcion.Recibido))
                .as("los demás, repetidos del que se registró")
                .hasSize(A_LA_VEZ - 1)
                .allSatisfy(resultado -> assertThat(resultado)
                        .isInstanceOfSatisfying(
                                ResultadoRecepcion.Duplicado.class,
                                duplicado -> assertThat(duplicado.originalId())
                                        .isEqualTo(recibidos.getFirst().archivoId())));
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM auditoria WHERE accion = 'ARCHIVO_DUPLICADO' AND registro_id = ?",
                        Integer.class,
                        recibidos.getFirst().archivoId()))
                .as("cada repetido queda auditado")
                .isEqualTo(A_LA_VEZ - 1);
    }

    private org.springframework.test.web.servlet.RequestBuilder subida(String nombre, byte[] contenido) {
        return multipart("/api/v1/archivos")
                .file(new MockMultipartFile("archivo", nombre, MediaType.APPLICATION_OCTET_STREAM_VALUE, contenido))
                .param("tipo", "PARTIDAS_ABIERTAS_ERP")
                .with(UsuariosDePrueba.sesion(usuarios, "ANALISTA"))
                .with(csrf());
    }

    private int registrados(String nombre) {
        Integer cuantos = jdbc.queryForObject(
                "SELECT count(*) FROM archivos_ingestados WHERE nombre_original = ?", Integer.class, nombre);
        return cuantos == null ? 0 : cuantos;
    }
}
