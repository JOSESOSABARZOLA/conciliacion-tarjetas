package com.veris.conciliacion.batch.almacen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.veris.conciliacion.core.puertos.AlmacenArchivos.AlmacenNoDisponible;
import com.veris.conciliacion.core.puertos.AlmacenArchivos.ArchivoAlmacenado;
import com.veris.conciliacion.core.puertos.AlmacenArchivos.ArchivoDemasiadoGrande;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("Almacén de archivos en un volumen, por huella (TSK-016; DEC-023)")
class AlmacenArchivosVolumenTest {

    private static final long UN_MEGA = 1024L * 1024;
    private static final byte[] CONTENIDO = "contenido sintético de prueba".getBytes(StandardCharsets.UTF_8);

    @TempDir
    private Path raiz;

    private AlmacenArchivosVolumen almacen() {
        return new AlmacenArchivosVolumen(raiz);
    }

    private static InputStream flujo(byte[] bytes) {
        return new ByteArrayInputStream(bytes);
    }

    private static String sha256(byte[] bytes) throws NoSuchAlgorithmException {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private long archivosGuardados() throws IOException {
        try (Stream<Path> rutas = Files.walk(raiz)) {
            return rutas.filter(Files::isRegularFile)
                    .filter(r -> !r.startsWith(raiz.resolve(".temporal")))
                    .count();
        }
    }

    @Test
    @DisplayName("CP-002-01-1 Guarda una copia idéntica byte a byte, con su huella, en aa/bb/<huella>")
    void copiaIdentica() throws Exception {
        ArchivoAlmacenado guardado = almacen().guardar(flujo(CONTENIDO), UN_MEGA);

        String huella = sha256(CONTENIDO);
        assertThat(guardado.huella()).isEqualTo(huella);
        assertThat(guardado.tamanoBytes()).isEqualTo(CONTENIDO.length);
        assertThat(guardado.ruta()).isEqualTo(huella.substring(0, 2) + "/" + huella.substring(2, 4) + "/" + huella);
        assertThat(guardado.yaExistia()).isFalse();
        assertThat(Files.readAllBytes(raiz.resolve(guardado.ruta()))).isEqualTo(CONTENIDO);
        try (InputStream leido = almacen().abrir(guardado.ruta())) {
            assertThat(leido.readAllBytes()).isEqualTo(CONTENIDO);
        }
    }

    @Test
    @DisplayName("DEC-023 El archivo guardado queda de solo lectura")
    void soloLectura() {
        ArchivoAlmacenado guardado = almacen().guardar(flujo(CONTENIDO), UN_MEGA);
        assertThat(Files.isWritable(raiz.resolve(guardado.ruta()))).isFalse();
    }

    @Test
    @DisplayName("DEC-023 El mismo contenido dos veces no se duplica: misma ruta, marcada como existente")
    void mismoContenido() throws IOException {
        ArchivoAlmacenado primero = almacen().guardar(flujo(CONTENIDO), UN_MEGA);
        ArchivoAlmacenado segundo = almacen().guardar(flujo(CONTENIDO), UN_MEGA);

        assertThat(segundo.ruta()).isEqualTo(primero.ruta());
        assertThat(segundo.yaExistia()).isTrue();
        assertThat(archivosGuardados()).isEqualTo(1);
    }

    @Test
    @DisplayName("CP-SEC050-1 Un archivo que supera el tamaño máximo no se guarda, ni a medias")
    void demasiadoGrande() throws IOException {
        byte[] grande = new byte[(int) UN_MEGA + 1];

        assertThatThrownBy(() -> almacen().guardar(flujo(grande), UN_MEGA))
                .isInstanceOfSatisfying(
                        ArchivoDemasiadoGrande.class,
                        e -> assertThat(e.limiteBytes()).isEqualTo(UN_MEGA));
        assertThat(archivosGuardados()).isZero();
        try (Stream<Path> temporales = Files.list(raiz.resolve(".temporal"))) {
            assertThat(temporales).isEmpty();
        }
    }

    @Test
    @DisplayName("CP-SEC050-2 Un archivo justo del tamaño máximo se guarda")
    void justoElMaximo() {
        assertThat(almacen().guardar(flujo(CONTENIDO), CONTENIDO.length).tamanoBytes())
                .isEqualTo(CONTENIDO.length);
    }

    @Test
    @DisplayName("CP-002-04-1 Si la copia no se puede guardar, se informa y no queda nada")
    void noSePuedeGuardar() throws IOException {
        // La raíz es un archivo, no una carpeta: el almacén no puede crear nada dentro
        Path noEsCarpeta = Files.writeString(raiz.resolve("no-es-carpeta"), "x");
        AlmacenArchivosVolumen almacen = new AlmacenArchivosVolumen(noEsCarpeta);

        assertThatThrownBy(() -> almacen.guardar(flujo(CONTENIDO), UN_MEGA)).isInstanceOf(AlmacenNoDisponible.class);
        assertThat(Files.readString(noEsCarpeta)).isEqualTo("x");
    }

    @ParameterizedTest(name = "CP-SEC051-1 «{0}» no es una ruta del almacén")
    @ValueSource(strings = {"../fuera", "/etc/passwd", "LIQUIDACION.xls", "ab/cd/../../fuera", "AB/CD/0", ""})
    void rutaQueNoEsDeHuella(String ruta) {
        assertThatThrownBy(() -> almacen().abrir(ruta)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("CP-SEC051-2 Abrir una ruta válida que no existe falla con su mensaje")
    void rutaInexistente() {
        String inexistente = "00/00/" + "0".repeat(64);
        assertThatThrownBy(() -> almacen().abrir(inexistente))
                .isInstanceOf(AlmacenNoDisponible.class)
                .hasMessageContaining(inexistente);
    }

    @Test
    @DisplayName("Un tamaño máximo que no es positivo es un error de quien llama")
    void tamanoNoPositivo() {
        assertThatThrownBy(() -> almacen().guardar(flujo(CONTENIDO), 0)).isInstanceOf(IllegalArgumentException.class);
    }
}
