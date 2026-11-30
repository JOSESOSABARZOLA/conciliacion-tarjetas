package com.veris.conciliacion.batch.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import com.veris.conciliacion.batch.ingestion.CanalRecepcion.ArchivoDisponible;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@DisplayName("La carpeta local que hace de SFTP (DEC-059)")
class CarpetaLocalTest {

    @TempDir
    private Path raiz;

    @TempDir
    private Path fueraDeLaCarpeta;

    @Test
    @DisplayName("CP-001-01-2 Lista los archivos de cada banco, sin ocultos, sin subcarpetas y sin borrar nada")
    void listaSoloLoQueLlega() throws IOException {
        Path banco = Files.createDirectories(raiz.resolve("banco-a"));
        Files.writeString(banco.resolve("LIQUIDADOS_A.XLS"), "a");
        Files.writeString(banco.resolve(".LIQUIDADOS_B.XLS.part"), "copiándose");
        Files.writeString(Files.createDirectories(banco.resolve("anterior")).resolve("LIQUIDADOS_C.XLS"), "c");
        Files.writeString(raiz.resolve("SUELTO.XLS"), "sin banco");

        assertThat(new CarpetaLocal(raiz).listar())
                .extracting(ArchivoDisponible::bancoCodigo, ArchivoDisponible::nombre, ArchivoDisponible::tamanoBytes)
                .containsExactly(tuple("banco-a", "LIQUIDADOS_A.XLS", 1L));
        assertThat(banco.resolve("LIQUIDADOS_A.XLS")).exists();
    }

    @Test
    @DisplayName("CP-SEC051-4 Un enlace simbólico en la carpeta no se sigue ni se lee")
    void sinEnlaces() throws IOException {
        Path banco = Files.createDirectories(raiz.resolve("banco-a"));
        Path fuera = Files.writeString(fueraDeLaCarpeta.resolve("otro.txt"), "fuera de la carpeta");
        Files.createSymbolicLink(banco.resolve("LIQUIDADOS_A.XLS"), fuera);
        Files.createSymbolicLink(raiz.resolve("banco-b"), banco);

        CarpetaLocal carpeta = new CarpetaLocal(raiz);

        assertThat(carpeta.listar()).isEmpty();
        ArchivoDisponible enlace = new ArchivoDisponible("banco-a", "LIQUIDADOS_A.XLS", 7, Instant.EPOCH);
        assertThatThrownBy(() -> carpeta.abrir(enlace).close()).isInstanceOf(IOException.class);
    }

    @Test
    @DisplayName("CP-SEC051-5 Un código de banco o un nombre que intentan salir de la carpeta no se abren")
    void sinSalirDeLaCarpeta() throws IOException {
        Files.createDirectories(raiz.resolve("banco-a"));
        CarpetaLocal carpeta = new CarpetaLocal(raiz);

        assertThatThrownBy(() -> carpeta.abrir(new ArchivoDisponible("..", "x", 1, Instant.EPOCH)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> carpeta.abrir(new ArchivoDisponible("banco-a", "../../x", 1, Instant.EPOCH)))
                .isInstanceOf(IOException.class);
    }

    @Test
    @DisplayName("CP-001-01-3 El contenido que entrega es el del archivo, byte a byte")
    void abreElContenido() throws IOException {
        Path banco = Files.createDirectories(raiz.resolve("banco-a"));
        Files.writeString(banco.resolve("LIQUIDADOS_A.XLS"), "contenido sintético");
        CarpetaLocal carpeta = new CarpetaLocal(raiz);

        try (InputStream contenido = carpeta.abrir(carpeta.listar().getFirst())) {
            assertThat(new String(contenido.readAllBytes(), StandardCharsets.UTF_8))
                    .isEqualTo("contenido sintético");
        }
    }

    @Test
    @DisplayName("CP-001-05-2 Si la carpeta desaparece, el canal no está disponible")
    void carpetaQueDesaparece() throws IOException {
        Path carpeta = Files.createDirectories(raiz.resolve("recepcion"));
        CarpetaLocal canal = new CarpetaLocal(carpeta);
        Files.delete(carpeta);

        assertThatThrownBy(canal::listar).isInstanceOf(CanalRecepcion.CanalNoDisponible.class);
    }

    @Test
    @DisplayName("CP-SEC072-8 Una carpeta de recepción que no existe impide arrancar")
    void carpetaInexistente() {
        assertThatThrownBy(() -> new CarpetaLocal(raiz.resolve("no-existe")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("CONCILIACION_RECEPCION_CARPETA");
    }
}
