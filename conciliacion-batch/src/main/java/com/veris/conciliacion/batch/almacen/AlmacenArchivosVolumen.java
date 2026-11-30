package com.veris.conciliacion.batch.almacen;

import com.veris.conciliacion.batch.configuracion.PropiedadesAlmacen;
import com.veris.conciliacion.core.puertos.AlmacenArchivos;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * El almacén en un volumen del servidor (DEC-023), direccionado por huella: {@code <raíz>/aa/bb/<sha256>}, donde
 * {@code aa} y {@code bb} son los cuatro primeros caracteres de la huella. El contenido se copia a un temporal del
 * mismo volumen mientras se calcula la huella y se cuenta el tamaño; solo al terminar se mueve a su sitio, en un único
 * paso y de solo lectura. Un fallo no deja nada a medias.
 */
@Component
public class AlmacenArchivosVolumen implements AlmacenArchivos {

    private static final Pattern RUTA = Pattern.compile("[0-9a-f]{2}/[0-9a-f]{2}/[0-9a-f]{64}");
    private static final String TEMPORAL = ".temporal";
    private static final int BLOQUE = 64 * 1024;

    private final Path raiz;

    @Autowired
    public AlmacenArchivosVolumen(PropiedadesAlmacen propiedades) {
        this(Path.of(propiedades.ruta()));
    }

    AlmacenArchivosVolumen(Path raiz) {
        this.raiz = raiz.toAbsolutePath().normalize();
    }

    @Override
    public ArchivoAlmacenado guardar(InputStream contenido, long tamanoMaximoBytes) {
        Objects.requireNonNull(contenido, "contenido");
        if (tamanoMaximoBytes <= 0) {
            throw new IllegalArgumentException("El tamaño máximo tiene que ser positivo");
        }
        Path temporal = null;
        try {
            Path carpetaTemporal = Files.createDirectories(raiz.resolve(TEMPORAL));
            temporal = Files.createTempFile(carpetaTemporal, "recibiendo-", ".tmp");
            MessageDigest sha256 = sha256();
            long tamano = copiar(new DigestInputStream(contenido, sha256), temporal, tamanoMaximoBytes);
            String huella = HexFormat.of().formatHex(sha256.digest());
            String ruta = rutaDe(huella);
            Path destino = raiz.resolve(ruta);
            if (Files.exists(destino)) {
                return new ArchivoAlmacenado(huella, tamano, ruta, true);
            }
            Files.createDirectories(destino.getParent());
            boolean movido = mover(temporal, destino);
            if (!movido) {
                return new ArchivoAlmacenado(huella, tamano, ruta, true);
            }
            temporal = null;
            soloLectura(destino);
            return new ArchivoAlmacenado(huella, tamano, ruta, false);
        } catch (IOException e) {
            throw new AlmacenNoDisponible("No se pudo guardar el archivo en el almacén", e);
        } finally {
            borrar(temporal);
        }
    }

    @Override
    public InputStream abrir(String ruta) {
        Objects.requireNonNull(ruta, "ruta");
        if (!RUTA.matcher(ruta).matches()) {
            throw new IllegalArgumentException("No es una ruta del almacén: se direcciona por huella (SEC-051)");
        }
        Path archivo = raiz.resolve(ruta).normalize();
        try {
            return Files.newInputStream(archivo);
        } catch (NoSuchFileException e) {
            throw new AlmacenNoDisponible("El almacén no tiene el archivo " + ruta, e);
        } catch (IOException e) {
            throw new AlmacenNoDisponible("No se pudo leer el archivo " + ruta, e);
        }
    }

    /** La ruta de una huella: {@code aa/bb/<huella>}. */
    static String rutaDe(String huella) {
        return huella.substring(0, 2) + "/" + huella.substring(2, 4) + "/" + huella;
    }

    private static long copiar(InputStream origen, Path destino, long maximo) throws IOException {
        long total = 0;
        byte[] bloque = new byte[BLOQUE];
        try (InputStream entrada = origen;
                OutputStream salida = Files.newOutputStream(destino)) {
            int leidos;
            while ((leidos = entrada.read(bloque)) != -1) {
                total += leidos;
                if (total > maximo) {
                    throw new ArchivoDemasiadoGrande(maximo);
                }
                salida.write(bloque, 0, leidos);
            }
        }
        return total;
    }

    /** Mueve el temporal a su sitio; falso si otro proceso guardó el mismo contenido a la vez, idéntico por su huella. */
    private static boolean mover(Path temporal, Path destino) throws IOException {
        try {
            Files.move(temporal, destino, StandardCopyOption.ATOMIC_MOVE);
            return true;
        } catch (FileAlreadyExistsException e) {
            return false;
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temporal, destino);
            return true;
        }
    }

    private static void soloLectura(Path archivo) {
        if (!archivo.toFile().setReadOnly()) {
            throw new AlmacenNoDisponible("No se pudo dejar en solo lectura " + archivo.getFileName(), null);
        }
    }

    private static void borrar(Path temporal) {
        if (temporal != null) {
            try {
                Files.deleteIfExists(temporal);
            } catch (IOException e) {
                // El temporal queda en .temporal/ y no tiene huella: no se confunde con un archivo guardado
            }
        }
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("La JVM no tiene SHA-256", e);
        }
    }
}
