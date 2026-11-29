package com.veris.conciliacion.core.pack;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * Lee packs de disco para las pruebas: los sintéticos de {@code src/test/resources/packs/base/} y los reales de
 * {@code config/}. En la aplicación esto lo hace {@code batch}; el núcleo solo recibe el contenido (AP-186).
 */
final class PacksDePrueba {

    /** La carpeta {@code config/} del repositorio, vista desde el módulo. */
    static final Path CONFIG = Path.of("..", "config");

    static final String BANCO = "banco-prueba";

    private PacksDePrueba() {}

    /** Los esquemas reales de {@code config/schema/}: las pruebas comprueban también los esquemas. */
    static EsquemasPack esquemas() {
        Map<String, String> esquemas = new HashMap<>();
        for (String nombre : EsquemasPack.nombresRequeridos()) {
            esquemas.put(nombre, leerTexto(CONFIG.resolve("schema").resolve(nombre)));
        }
        return new EsquemasPack(esquemas);
    }

    static ContenidoPack comunBase() {
        return leer(AmbitoPack.COMUN, BankPackLoader.CARPETA_COMUN, base().resolve("common"));
    }

    static ContenidoPack liquidadorBase() {
        return leer(AmbitoPack.LIQUIDADOR, BANCO, base().resolve("banks").resolve(BANCO));
    }

    /** Los YAML de una carpeta, sin {@code samples/} ni {@code golden/}, como los entregaría {@code batch}. */
    static ContenidoPack leer(AmbitoPack ambito, String carpeta, Path directorio) {
        Map<String, String> archivos = new TreeMap<>();
        try (Stream<Path> rutas = Files.walk(directorio)) {
            rutas.filter(Files::isRegularFile)
                    .map(directorio::relativize)
                    .filter(ruta -> ruta.toString().endsWith(".yaml"))
                    .filter(ruta -> !ruta.startsWith("samples") && !ruta.startsWith("golden"))
                    .forEach(ruta ->
                            archivos.put(ruta.toString().replace('\\', '/'), leerTexto(directorio.resolve(ruta))));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return ContenidoPack.de(ambito, carpeta, archivos);
    }

    /** El mismo pack con un fragmento de un archivo sustituido; el fragmento tiene que aparecer una sola vez. */
    static ContenidoPack cambiar(ContenidoPack pack, String archivo, String antes, String despues) {
        String texto = pack.archivos().get(archivo);
        assertThat(texto).as(archivo).isNotNull();
        assertThat(texto.split(java.util.regex.Pattern.quote(antes), -1))
                .as("'%s' aparece una sola vez en %s", antes, archivo)
                .hasSize(2);
        return con(pack, archivo, texto.replace(antes, despues));
    }

    static ContenidoPack con(ContenidoPack pack, String archivo, String texto) {
        Map<String, String> archivos = new TreeMap<>(pack.archivos());
        archivos.put(archivo, texto);
        return ContenidoPack.de(pack.ambito(), pack.carpeta(), archivos);
    }

    static ContenidoPack sin(ContenidoPack pack, String archivo) {
        Map<String, String> archivos = new TreeMap<>(pack.archivos());
        assertThat(archivos.remove(archivo)).as(archivo).isNotNull();
        return ContenidoPack.de(pack.ambito(), pack.carpeta(), archivos);
    }

    static ContenidoPack enCarpeta(ContenidoPack pack, String carpeta) {
        return ContenidoPack.de(pack.ambito(), carpeta, pack.archivos());
    }

    private static Path base() {
        try {
            return Path.of(PacksDePrueba.class.getResource("/packs/base").toURI());
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String leerTexto(Path archivo) {
        try {
            return Files.readString(archivo, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
