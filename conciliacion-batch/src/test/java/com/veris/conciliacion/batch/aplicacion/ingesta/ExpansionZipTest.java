package com.veris.conciliacion.batch.aplicacion.ingesta;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import com.veris.conciliacion.batch.configuracion.PropiedadesEntrada;
import com.veris.conciliacion.core.puertos.AlmacenArchivos;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Predicate;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Los ZIP no confiables (DEC-014; SEC-050, SEC-051). Los archivos maliciosos los genera la prueba y no se versionan;
 * los Excel son sintéticos: solo la firma OLE2 y bytes al azar.
 */
@DisplayName("Expansión de un ZIP con sus límites (DEC-014)")
class ExpansionZipTest {

    private static final PropiedadesEntrada LIMITES =
            new PropiedadesEntrada(1024L * 1024, 65_536, new PropiedadesEntrada.Zip(4, 4L * 1024 * 1024, 100));
    private static final byte[] FIRMA_OLE2 = {
        (byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0, (byte) 0xA1, (byte) 0xB1, 0x1A, (byte) 0xE1
    };
    private static final Predicate<String> XLS = nombre -> nombre.toUpperCase().endsWith(".XLS");

    private final AlmacenEnMemoria almacen = new AlmacenEnMemoria();
    private final Random azar = new Random(20261129L);

    @Test
    @DisplayName("CP-015-02-6 Los Excel de liquidación se guardan; las copias en texto y lo demás solo se anotan")
    void clasificaLosMiembros() {
        byte[] zip = zip(Map.of(
                "LIQUIDADOS_A.XLS", excel(2048),
                "LIQUIDADOS_A.TXT", azar(512),
                "LEEME.PDF", azar(256)));

        List<ExpansionZip.Miembro> miembros = expandir(zip, LIMITES);

        assertThat(miembros)
                .extracting(ExpansionZip.Miembro::nombre, ExpansionZip.Miembro::clase)
                .containsExactlyInAnyOrder(
                        tuple("LIQUIDADOS_A.XLS", ExpansionZip.Clase.LIQUIDACION),
                        tuple("LIQUIDADOS_A.TXT", ExpansionZip.Clase.COPIA_EN_TEXTO),
                        tuple("LEEME.PDF", ExpansionZip.Clase.DESCONOCIDO));
        assertThat(almacen.guardados).hasSize(1);
        assertThat(miembros)
                .filteredOn(m -> m.clase() == ExpansionZip.Clase.LIQUIDACION)
                .singleElement()
                .satisfies(m -> assertThat(m.tamanoBytes()).isEqualTo(2048));
    }

    @Test
    @DisplayName("CP-SEC050-2 Un ZIP con más miembros que el máximo se rechaza")
    void demasiadosMiembros() {
        Map<String, byte[]> miembros = new LinkedHashMap<>();
        for (int i = 0; i <= LIMITES.zip().miembros(); i++) {
            miembros.put("COPIA_" + i + ".TXT", azar(64));
        }

        assertThatThrownBy(() -> expandir(zip(miembros), LIMITES))
                .isInstanceOf(ExpansionZip.ZipNoValido.class)
                .hasMessageContaining("más de 4 archivos");
    }

    @Test
    @DisplayName(
            "CP-SEC050-3 Una bomba de descompresión se corta al pasar la relación máxima, sin descomprimirla entera")
    void bombaDeDescompresion() {
        byte[] bomba = zip(Map.of("CEROS.TXT", new byte[3 * 1024 * 1024]));

        assertThat(bomba.length).as("el ZIP es diminuto").isLessThan(32 * 1024);
        assertThatThrownBy(() -> expandir(bomba, LIMITES))
                .isInstanceOf(ExpansionZip.ZipNoValido.class)
                .hasMessageContaining("relación de compresión");
    }

    @Test
    @DisplayName("CP-SEC050-4 Lo descomprimido no puede pasar el máximo aunque la relación de compresión sea normal")
    void descomprimidoMaximo() {
        Map<String, byte[]> miembros = new LinkedHashMap<>();
        for (int i = 0; i < 4; i++) {
            miembros.put("COPIA_" + i + ".TXT", azar(1024 * 1024 + 1));
        }

        assertThatThrownBy(() -> expandir(zip(miembros), LIMITES))
                .isInstanceOf(ExpansionZip.ZipNoValido.class)
                .hasMessageContaining("Lo descomprimido supera");
    }

    @Test
    @DisplayName("CP-SEC050-5 Un ZIP dentro de otro se rechaza, aunque se llame como un Excel")
    void zipAnidado() {
        byte[] interior = zip(Map.of("LIQUIDADOS_A.XLS", excel(128)));

        assertThatThrownBy(() -> expandir(zip(Map.of("LIQUIDADOS_B.XLS", interior)), LIMITES))
                .isInstanceOf(ExpansionZip.ZipNoValido.class)
                .hasMessageContaining("otro ZIP");
    }

    @Test
    @DisplayName("CP-SEC050-6 Un ZIP cifrado se rechaza")
    void zipCifrado() {
        byte[] cifrado = zip(Map.of("LIQUIDADOS_A.XLS", excel(128)));
        // Bit 0 de los indicadores de la cabecera local: el miembro está cifrado (APPNOTE.TXT §4.4.4)
        cifrado[6] |= 1;

        assertThatThrownBy(() -> expandir(cifrado, LIMITES))
                .isInstanceOf(ExpansionZip.ZipNoValido.class)
                .hasMessageContaining("dañado o cifrado");
    }

    @Test
    @DisplayName("CP-SEC050-7 Un Excel del ZIP que supera el tamaño máximo hace rechazar el ZIP")
    void miembroDemasiadoGrande() {
        byte[] zip = zip(Map.of("LIQUIDADOS_A.XLS", excel((int) (LIMITES.tamano() + 1))));

        assertThatThrownBy(() -> expandir(zip, LIMITES))
                .isInstanceOf(ExpansionZip.ZipNoValido.class)
                .hasMessageContaining("supera el tamaño máximo");
    }

    @Test
    @DisplayName("CP-SEC051-2 Un miembro con ruta, con '..' o con caracteres de control hace rechazar el ZIP")
    void nombresQueSonRutas() {
        for (String nombre : List.of("../LIQUIDADOS_A.XLS", "sub/LIQUIDADOS_A.XLS", "..\\A.XLS", "A\u0000.XLS")) {
            assertThatThrownBy(() -> expandir(zip(Map.of(nombre, excel(64))), LIMITES))
                    .as(nombre)
                    .isInstanceOf(ExpansionZip.ZipNoValido.class)
                    .hasMessageContaining("no es válido");
        }
    }

    @Test
    @DisplayName("CP-SEC051-3 Un ZIP con carpetas se rechaza")
    void carpetas() {
        assertThatThrownBy(() -> expandir(zip(Map.of("carpeta/", new byte[0])), LIMITES))
                .isInstanceOf(ExpansionZip.ZipNoValido.class)
                .hasMessageContaining("carpetas");
    }

    @Test
    @DisplayName("CP-SEC053-3 Un archivo que no es un ZIP, aunque empiece igual, se rechaza como dañado")
    void zipDanado() {
        byte[] danado = zip(Map.of("LIQUIDADOS_A.XLS", excel(4096)));
        byte[] truncado = Arrays.copyOf(danado, 60);

        assertThatThrownBy(() -> expandir(truncado, LIMITES)).isInstanceOf(ExpansionZip.ZipNoValido.class);
    }

    private List<ExpansionZip.Miembro> expandir(byte[] zip, PropiedadesEntrada limites) {
        return ExpansionZip.expandir(new ByteArrayInputStream(zip), zip.length, limites, XLS, almacen);
    }

    private byte[] excel(int tamano) {
        byte[] contenido = azar(tamano);
        System.arraycopy(FIRMA_OLE2, 0, contenido, 0, Math.min(FIRMA_OLE2.length, tamano));
        return contenido;
    }

    private byte[] azar(int tamano) {
        byte[] contenido = new byte[tamano];
        azar.nextBytes(contenido);
        return contenido;
    }

    private static byte[] zip(Map<String, byte[]> miembros) {
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(salida)) {
            for (Map.Entry<String, byte[]> miembro : miembros.entrySet()) {
                zip.putNextEntry(new ZipEntry(miembro.getKey()));
                zip.write(miembro.getValue());
                zip.closeEntry();
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return salida.toByteArray();
    }

    /** Un almacén en memoria: la prueba no toca el disco. */
    private static final class AlmacenEnMemoria implements AlmacenArchivos {

        private final Map<String, byte[]> guardados = new LinkedHashMap<>();

        @Override
        public ArchivoAlmacenado guardar(InputStream contenido, long tamanoMaximoBytes) {
            try {
                byte[] bytes = contenido.readNBytes((int) tamanoMaximoBytes + 1);
                if (bytes.length > tamanoMaximoBytes) {
                    throw new ArchivoDemasiadoGrande(tamanoMaximoBytes);
                }
                String huella = HexFormat.of()
                        .formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
                boolean yaExistia = guardados.putIfAbsent(huella, bytes) != null;
                return new ArchivoAlmacenado(huella, bytes.length, huella, yaExistia);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException(e);
            }
        }

        @Override
        public InputStream abrir(String ruta) {
            return new ByteArrayInputStream(guardados.get(ruta));
        }
    }
}
