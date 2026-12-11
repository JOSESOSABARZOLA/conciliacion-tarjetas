package com.veris.conciliacion.api.integracion.rendimiento;

import static org.assertj.core.api.Assertions.assertThat;

import com.veris.conciliacion.api.integracion.BaseDeDatosDePrueba;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryPoolMXBean;
import java.lang.management.MemoryType;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import java.util.function.ToLongFunction;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Lo común a las campañas de volumen del PROMPT 22.2 ({@code 12-PLAN-PRUEBAS-VOLUMEN.md} §7): medir una etapa con su
 * pico de heap y su recolector, las condiciones de parada del equipo y de la base, las medianas con su rango y el
 * informe de cada escenario.
 */
final class CampanaDeVolumen {

    private static final Logger LOG = LoggerFactory.getLogger(CampanaDeVolumen.class);

    /** Condiciones de parada comunes (12-PLAN-PRUEBAS-VOLUMEN §7). */
    private static final long DISCO_MINIMO = 50L << 30;

    private static final long MEMORIA_MAXIMA_PORCENTAJE = 90;
    private static final ZoneId ZONA_NEGOCIO = ZoneId.of("America/Guayaquil");

    private CampanaDeVolumen() {}

    /** Lo que tardó una etapa, el pico de heap de la JVM mientras tanto y el tiempo del recolector. */
    record Medida(long milisegundos, long picoMb, long recolectorMs) {}

    record Medido<T>(T valor, Medida medida) {}

    /** Una ejecución: sus etapas en orden, y lo que se anota aparte (conteos, motivo, tamaños). */
    record Ejecucion(Map<String, Medida> etapas, Map<String, String> datos) {

        long ms(String etapa) {
            return etapas.get(etapa).milisegundos();
        }

        long total(List<String> suma) {
            return suma.stream().mapToLong(this::ms).sum();
        }

        long pico() {
            return etapas.values().stream().mapToLong(Medida::picoMb).max().orElse(0);
        }

        long dato(String clave) {
            return Long.parseLong(datos.get(clave));
        }
    }

    /** Parada: la prueba tiene que escribir en el contenedor de la campaña, nunca en otra base. */
    static void comprobarQueEsLaBaseDelContenedor(JdbcTemplate jdbc) {
        String esperada = BaseDeDatosDePrueba.propiedades().get("spring.datasource.url");
        String usada = jdbc.execute(
                (ConnectionCallback<String>) conexion -> conexion.getMetaData().getURL());
        assertThat(usada)
                .as("Parada: la prueba no apunta al contenedor de la campaña")
                .startsWith(esperada.split("\\?")[0]);
    }

    /** Ejecuta la acción y anota cuánto tardó, el pico de heap y el tiempo del recolector mientras tanto. */
    static <T> Medido<T> medir(String que, Supplier<T> accion) {
        List<MemoryPoolMXBean> zonas = ManagementFactory.getMemoryPoolMXBeans().stream()
                .filter(zona -> zona.getType() == MemoryType.HEAP)
                .toList();
        List<GarbageCollectorMXBean> recolectores = ManagementFactory.getGarbageCollectorMXBeans();
        System.gc();
        zonas.forEach(MemoryPoolMXBean::resetPeakUsage);
        long recolectorAntes = tiempoDelRecolector(recolectores);
        Instant inicio = Instant.now();
        T valor = accion.get();
        long milisegundos = Duration.between(inicio, Instant.now()).toMillis();
        long pico =
                zonas.stream().mapToLong(zona -> zona.getPeakUsage().getUsed()).sum() >> 20;
        Medida medida = new Medida(milisegundos, pico, tiempoDelRecolector(recolectores) - recolectorAntes);
        LOG.info("MEDICION {}: {} ms, pico de {} MB, recolector {} ms", que, milisegundos, pico, medida.recolectorMs());
        return new Medido<>(valor, medida);
    }

    private static long tiempoDelRecolector(List<GarbageCollectorMXBean> recolectores) {
        return recolectores.stream()
                .mapToLong(GarbageCollectorMXBean::getCollectionTime)
                .filter(ms -> ms > 0)
                .sum();
    }

    /** Las condiciones de parada del equipo: 50 GB de disco libre y no más del 90 % de su memoria en uso. */
    static void comprobarElEquipo(Path salida) {
        try {
            Files.createDirectories(salida);
            assertThat(Files.getFileStore(salida).getUsableSpace())
                    .as("Parada: menos de 50 GB de disco libre")
                    .isGreaterThanOrEqualTo(DISCO_MINIMO);
            assertThat(memoriaEnUsoDelEquipo())
                    .as("Parada: más del 90 % de la memoria del equipo en uso")
                    .isLessThanOrEqualTo(MEMORIA_MAXIMA_PORCENTAJE);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** El porcentaje de memoria del equipo en uso, según Linux; fuera de Linux no se comprueba. */
    private static long memoriaEnUsoDelEquipo() throws IOException {
        Path memoria = Path.of("/proc/meminfo");
        if (!Files.isReadable(memoria)) {
            return 0;
        }
        Map<String, Long> kb = new LinkedHashMap<>();
        for (String linea : Files.readAllLines(memoria, StandardCharsets.UTF_8)) {
            String[] partes = linea.split(":\\s+");
            if (partes.length == 2) {
                kb.put(partes[0], Long.parseLong(partes[1].replace(" kB", "").trim()));
            }
        }
        return 100 - kb.getOrDefault("MemAvailable", 0L) * 100 / kb.getOrDefault("MemTotal", 1L);
    }

    /** Los tamaños de {@code campana.tamanos}, separados por comas, o los de siempre. */
    static int[] tamanos(int[] porOmision) {
        String pedidos = System.getProperty("campana.tamanos");
        if (pedidos == null || pedidos.isBlank()) {
            return porOmision;
        }
        return Arrays.stream(pedidos.split(","))
                .map(String::trim)
                .mapToInt(Integer::parseInt)
                .toArray();
    }

    static long mediana(List<Ejecucion> ejecuciones, ToLongFunction<Ejecucion> valor) {
        long[] valores = ejecuciones.stream().mapToLong(valor).sorted().toArray();
        return valores[valores.length / 2];
    }

    static String rango(List<Ejecucion> ejecuciones, ToLongFunction<Ejecucion> valor) {
        long minimo = ejecuciones.stream().mapToLong(valor).min().orElse(0);
        long maximo = ejecuciones.stream().mapToLong(valor).max().orElse(0);
        return minimo == maximo ? miles(minimo) : miles(minimo) + " a " + miles(maximo);
    }

    static String segundos(List<Ejecucion> ejecuciones, String etapa) {
        return segundos(ejecuciones, e -> e.ms(etapa));
    }

    /** La mediana en segundos y, entre paréntesis, el rango de las ejecuciones. */
    static String segundos(List<Ejecucion> ejecuciones, ToLongFunction<Ejecucion> ms) {
        long minimo = ejecuciones.stream().mapToLong(ms).min().orElse(0);
        long maximo = ejecuciones.stream().mapToLong(ms).max().orElse(0);
        return "%s s (%s a %s)".formatted(centesimas(mediana(ejecuciones, ms)), centesimas(minimo), centesimas(maximo));
    }

    static String porSegundo(long cuantos, List<Ejecucion> ejecuciones, ToLongFunction<Ejecucion> ms) {
        long mediana = mediana(ejecuciones, ms);
        return miles(mediana == 0 ? 0 : cuantos * 1000L / mediana);
    }

    static String heap(List<Ejecucion> ejecuciones) {
        return "%d MB (%s MB)".formatted(mediana(ejecuciones, Ejecucion::pico), rango(ejecuciones, Ejecucion::pico));
    }

    static String centesimas(long ms) {
        return "%d,%02d".formatted(ms / 1000, ms % 1000 / 10);
    }

    static String miles(long valor) {
        return String.format(Locale.ROOT, "%,d", valor).replace(',', '.');
    }

    /** Las cifras de un escenario: la tabla de medianas del documento de resultados y, debajo, cada ejecución. */
    static final class Informe {

        private final Path salida;
        private final String escenario;
        private final String condiciones;
        private final List<String> tabla = new ArrayList<>();
        private final List<String> notas = new ArrayList<>();
        private final List<String> ejecuciones = new ArrayList<>();
        private final String inicio;

        /**
         * @param salida dónde se escribe, como {@code <escenario>.md}
         * @param condiciones lo que se anota tras el heap máximo: repeticiones, calentamiento, configuración
         */
        Informe(Path salida, String escenario, String condiciones) {
            this.salida = salida;
            this.escenario = escenario;
            this.condiciones = condiciones;
            this.inicio = LocalDateTime.now(ZONA_NEGOCIO).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
                    + "; carga del equipo " + cargaDelEquipo();
        }

        void cabecera(String... columnas) {
            tabla.add("| " + String.join(" | ", columnas) + " |");
            tabla.add("|" + "---|".repeat(columnas.length));
        }

        void fila(String... celdas) {
            tabla.add("| " + String.join(" | ", celdas) + " |");
        }

        void nota(String texto) {
            notas.add(texto);
        }

        Ejecucion anotar(long tamano, Ejecucion ejecucion) {
            StringBuilder linea = new StringBuilder("- ").append(miles(tamano)).append(":");
            ejecucion
                    .etapas()
                    .forEach((etapa, medida) -> linea.append(" %s %d ms, %d MB, recolector %d ms;"
                            .formatted(etapa, medida.milisegundos(), medida.picoMb(), medida.recolectorMs())));
            ejecucion.datos().forEach((clave, valor) -> linea.append(" %s: %s;".formatted(clave, valor)));
            ejecuciones.add(linea.toString());
            return ejecucion;
        }

        void escribir() throws IOException {
            List<String> lineas = new ArrayList<>();
            lineas.add("## " + escenario);
            lineas.add("");
            lineas.add("Inicio: " + inicio + ". Fin: "
                    + LocalDateTime.now(ZONA_NEGOCIO).format(DateTimeFormatter.ofPattern("HH:mm"))
                    + "; carga del equipo "
                    + cargaDelEquipo() + ". Heap máximo de la JVM: "
                    + (Runtime.getRuntime().maxMemory() >> 20)
                    + " MB. " + condiciones);
            lineas.add("");
            lineas.addAll(tabla);
            lineas.add("");
            notas.forEach(nota -> lineas.addAll(List.of(nota, "")));
            lineas.add("### Cada ejecución");
            lineas.add("");
            lineas.addAll(ejecuciones);
            Files.createDirectories(salida);
            Files.write(salida.resolve(escenario + ".md"), lineas, StandardCharsets.UTF_8);
        }

        private static String cargaDelEquipo() {
            Path carga = Path.of("/proc/loadavg");
            try {
                return Files.isReadable(carga)
                        ? Stream.of(Files.readString(carga).split(" "))
                                .limit(3)
                                .reduce((a, b) -> a + " " + b)
                                .orElse("?")
                        : "?";
            } catch (IOException e) {
                return "?";
            }
        }
    }
}
