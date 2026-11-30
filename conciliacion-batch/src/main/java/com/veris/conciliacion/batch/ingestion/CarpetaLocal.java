package com.veris.conciliacion.batch.ingestion;

import com.veris.conciliacion.batch.configuracion.PropiedadesRecepcion;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * La carpeta local que hace de SFTP mientras no haya acceso al real (DEC-059). Dentro, una subcarpeta por banco con su
 * código, como {@code diners/}; en ella, los archivos tal como llegarían. Solo se leen archivos normales del primer
 * nivel: sin enlaces, sin subcarpetas y sin los ocultos, que son los que se están copiando. Para dejar un archivo, se
 * copia con otro nombre y se renombra.
 */
@Component
public class CarpetaLocal implements CanalRecepcion {

    private static final String OCULTO = ".";

    private final Path raiz;

    @Autowired
    public CarpetaLocal(PropiedadesRecepcion propiedades) {
        this(propiedades.activa() ? Path.of(propiedades.carpeta()) : null);
    }

    CarpetaLocal(Path raiz) {
        if (raiz != null && !Files.isDirectory(raiz, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalStateException("CONCILIACION_RECEPCION_CARPETA no es una carpeta: " + raiz);
        }
        this.raiz = raiz == null ? null : raiz.toAbsolutePath().normalize();
    }

    @Override
    public String nombre() {
        return "carpeta-local";
    }

    @Override
    public List<ArchivoDisponible> listar() {
        if (raiz == null) {
            return List.of();
        }
        List<ArchivoDisponible> disponibles = new ArrayList<>();
        try (DirectoryStream<Path> bancos = Files.newDirectoryStream(raiz, CarpetaLocal::visible)) {
            for (Path banco : bancos) {
                if (Files.isDirectory(banco, LinkOption.NOFOLLOW_LINKS)) {
                    agregarArchivos(banco, disponibles);
                }
            }
        } catch (IOException e) {
            throw new CanalNoDisponible("No se puede leer la carpeta de recepción", e);
        }
        disponibles.sort(Comparator.comparing(ArchivoDisponible::bancoCodigo).thenComparing(ArchivoDisponible::nombre));
        return disponibles;
    }

    @Override
    public InputStream abrir(ArchivoDisponible archivo) throws IOException {
        Path ruta = carpetaDe(archivo.bancoCodigo()).resolve(archivo.nombre());
        if (!ruta.getParent().equals(carpetaDe(archivo.bancoCodigo()))) {
            throw new IOException("El archivo no está en la carpeta de su banco");
        }
        return Files.newInputStream(ruta, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS);
    }

    private void agregarArchivos(Path banco, List<ArchivoDisponible> disponibles) throws IOException {
        String codigo = banco.getFileName().toString();
        try (DirectoryStream<Path> archivos = Files.newDirectoryStream(banco, CarpetaLocal::visible)) {
            for (Path archivo : archivos) {
                BasicFileAttributes atributos =
                        Files.readAttributes(archivo, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                if (atributos.isRegularFile()) {
                    disponibles.add(new ArchivoDisponible(
                            codigo,
                            archivo.getFileName().toString(),
                            atributos.size(),
                            atributos.lastModifiedTime().toInstant()));
                }
            }
        }
    }

    private Path carpetaDe(String bancoCodigo) {
        Path carpeta = raiz.resolve(bancoCodigo).normalize();
        if (!raiz.equals(carpeta.getParent())) {
            throw new IllegalArgumentException("Código de banco no válido");
        }
        return carpeta;
    }

    private static boolean visible(Path ruta) {
        return !ruta.getFileName().toString().startsWith(OCULTO);
    }
}
