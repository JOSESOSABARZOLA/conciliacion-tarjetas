package com.veris.conciliacion.batch.aplicacion.parametros;

import com.veris.conciliacion.core.pack.AmbitoPack;
import com.veris.conciliacion.core.pack.BankPackLoader;
import com.veris.conciliacion.core.pack.ContenidoPack;
import com.veris.conciliacion.core.pack.EsquemasPack;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * Lee la carpeta {@code config/} para entregársela al núcleo, que no accede a archivos (AP-186): los esquemas, el
 * pack común y cada carpeta de {@code banks/} que tiene {@code bank.yaml}. Solo los YAML, sin {@code samples/} ni
 * {@code golden/}.
 */
final class LectorCarpetaConfig {

    /** Un pack es configuración escrita a mano: un archivo más grande que esto indica un error de despliegue. */
    private static final long TAMANO_MAXIMO_BYTES = 4L * 1024 * 1024;

    private static final String YAML = ".yaml";

    private LectorCarpetaConfig() {}

    /** Lo leído de {@code config/}. */
    record ConfigLeida(EsquemasPack esquemas, ContenidoPack comun, List<ContenidoPack> liquidadores) {}

    /**
     * @throws IllegalStateException si falta la carpeta, un esquema o el pack común: sin ellos no se puede desplegar
     */
    static ConfigLeida leer(Path config) {
        if (!Files.isDirectory(config)) {
            throw new IllegalStateException("No existe la carpeta de los packs: " + config.toAbsolutePath());
        }
        Path comun = config.resolve(BankPackLoader.CARPETA_COMUN);
        if (!Files.isDirectory(comun)) {
            throw new IllegalStateException("No existe el pack común: " + comun.toAbsolutePath());
        }
        return new ConfigLeida(
                esquemas(config.resolve("schema")),
                pack(AmbitoPack.COMUN, BankPackLoader.CARPETA_COMUN, comun),
                liquidadores(config.resolve("banks")));
    }

    private static EsquemasPack esquemas(Path carpeta) {
        Map<String, String> esquemas = new HashMap<>();
        for (String nombre : EsquemasPack.nombresRequeridos()) {
            Path archivo = carpeta.resolve(nombre);
            if (!Files.isRegularFile(archivo)) {
                throw new IllegalStateException("Falta el esquema " + archivo.toAbsolutePath());
            }
            esquemas.put(nombre, texto(archivo));
        }
        return new EsquemasPack(esquemas);
    }

    private static List<ContenidoPack> liquidadores(Path banks) {
        if (!Files.isDirectory(banks)) {
            return List.of();
        }
        try (Stream<Path> carpetas = Files.list(banks)) {
            return carpetas.filter(carpeta -> Files.isRegularFile(carpeta.resolve("bank.yaml")))
                    .sorted()
                    .map(carpeta ->
                            pack(AmbitoPack.LIQUIDADOR, carpeta.getFileName().toString(), carpeta))
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static ContenidoPack pack(AmbitoPack ambito, String nombre, Path carpeta) {
        Map<String, String> archivos = new TreeMap<>();
        try (Stream<Path> rutas = Files.walk(carpeta)) {
            rutas.filter(Files::isRegularFile)
                    .filter(ruta -> ruta.getFileName().toString().endsWith(YAML))
                    .map(carpeta::relativize)
                    .filter(ruta -> !ruta.startsWith("samples") && !ruta.startsWith("golden"))
                    .forEach(ruta -> archivos.put(ruta.toString().replace('\\', '/'), texto(carpeta.resolve(ruta))));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return ContenidoPack.de(ambito, nombre, archivos);
    }

    private static String texto(Path archivo) {
        try {
            if (Files.size(archivo) > TAMANO_MAXIMO_BYTES) {
                throw new IllegalStateException("El archivo de configuración es demasiado grande: " + archivo);
            }
            return Files.readString(archivo, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
