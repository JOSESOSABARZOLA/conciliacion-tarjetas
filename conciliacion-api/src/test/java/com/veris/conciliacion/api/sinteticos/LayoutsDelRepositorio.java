package com.veris.conciliacion.api.sinteticos;

import com.veris.conciliacion.core.pack.AmbitoPack;
import com.veris.conciliacion.core.pack.BankPack;
import com.veris.conciliacion.core.pack.BankPackLoader;
import com.veris.conciliacion.core.pack.ContenidoPack;
import com.veris.conciliacion.core.pack.EsquemasPack;
import com.veris.conciliacion.core.pack.LayoutDelPack;
import com.veris.conciliacion.core.pack.PackLoadReport;
import com.veris.conciliacion.core.pack.RolLayout;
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
 * Los layouts que usa el generador, tomados de los packs de {@code config/} y validados con el mismo cargador que la
 * aplicación: si un pack no es válido, el generador no escribe nada. Así los sintéticos siguen siempre al layout.
 */
record LayoutsDelRepositorio(LayoutDelPack liquidacionDiners, LayoutDelPack reporteBc) {

    private static final String DINERS = "diners";
    private static final String YAML = ".yaml";

    static LayoutsDelRepositorio leer(Path config) {
        ContenidoPack comun = pack(AmbitoPack.COMUN, BankPackLoader.CARPETA_COMUN, config.resolve("common"));
        ContenidoPack diners =
                pack(AmbitoPack.LIQUIDADOR, DINERS, config.resolve("banks").resolve(DINERS));
        PackLoadReport reporte = new BankPackLoader(esquemas(config)).cargar(comun, List.of(diners), "generador");
        if (!reporte.deshabilitados().isEmpty()) {
            throw new IllegalStateException("Packs no válidos: " + reporte.deshabilitados());
        }
        return new LayoutsDelRepositorio(
                unico(reporte.habilitados().get(DINERS), RolLayout.LIQUIDACION_ADQUIRENTE),
                unico(reporte.comun().orElseThrow(), RolLayout.PARTIDAS_ABIERTAS));
    }

    private static LayoutDelPack unico(BankPack pack, RolLayout rol) {
        List<LayoutDelPack> layouts =
                pack.layouts().stream().filter(layout -> layout.rol() == rol).toList();
        if (layouts.size() != 1) {
            throw new IllegalStateException("Se esperaba un layout " + rol.valor() + " y hay " + layouts.size());
        }
        return layouts.getFirst();
    }

    private static EsquemasPack esquemas(Path config) {
        Map<String, String> esquemas = new HashMap<>();
        for (String nombre : EsquemasPack.nombresRequeridos()) {
            esquemas.put(nombre, texto(config.resolve("schema").resolve(nombre)));
        }
        return new EsquemasPack(esquemas);
    }

    /** Los YAML de un pack, sin {@code samples/} ni {@code golden/}, como los lee la aplicación. */
    private static ContenidoPack pack(AmbitoPack ambito, String carpeta, Path directorio) {
        Map<String, String> archivos = new TreeMap<>();
        try (Stream<Path> rutas = Files.walk(directorio)) {
            rutas.filter(Files::isRegularFile)
                    .map(directorio::relativize)
                    .filter(ruta -> ruta.toString().endsWith(YAML))
                    .filter(ruta -> !ruta.startsWith("samples") && !ruta.startsWith("golden"))
                    .forEach(ruta -> archivos.put(ruta.toString().replace('\\', '/'), texto(directorio.resolve(ruta))));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return ContenidoPack.de(ambito, carpeta, archivos);
    }

    private static String texto(Path archivo) {
        try {
            return Files.readString(archivo, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
