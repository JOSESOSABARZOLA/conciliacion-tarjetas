package com.veris.conciliacion.api.integracion.rendimiento;

import static org.assertj.core.api.Assertions.assertThat;

import com.veris.conciliacion.api.integracion.BaseDeDatosDePrueba;
import com.veris.conciliacion.api.integracion.ConfiguracionDePrueba;
import com.veris.conciliacion.api.integracion.corrida.EscenarioDeConciliacion;
import com.veris.conciliacion.api.integracion.ingesta.ArchivosSinteticos;
import com.veris.conciliacion.api.sinteticos.VolumenSintetico;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaService;
import com.veris.conciliacion.batch.aplicacion.exportacion.ExportacionService;
import com.veris.conciliacion.batch.aplicacion.exportacion.ExportacionService.ArchivoGenerado;
import com.veris.conciliacion.batch.aplicacion.exportacion.ExportacionService.Solicitud;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaService;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryPoolMXBean;
import java.lang.management.MemoryType;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * La medición del motor con el volumen máximo (TSK-020; RNF-001, RNF-004, RNF-005) sobre PostgreSQL 18.7 real: 72.000
 * vales en tres archivos contra un reporte de 53.000 cuentas por cobrar, con los límites de entrada y el bloque de
 * {@code .env.example}. Cronometra la recepción de la entrega, la carga del reporte, cada paso de la corrida y el
 * archivo para el ERP, y deja el resultado en {@code target/medicion-de-volumen.md}.
 *
 * <p>No corre con {@code mvn verify}: se pide con {@code -Drendimiento=true}. Datos sintéticos; los tiempos dependen de
 * la máquina y quedan pendientes de validar en la infraestructura de despliegue.
 */
@Tag("rendimiento")
@EnabledIfSystemProperty(named = "rendimiento", matches = "true")
@SpringBootTest(
        properties = {
            ConfiguracionDePrueba.ALMACEN,
            ConfiguracionDePrueba.PACKS_RUTA,
            ConfiguracionDePrueba.PACKS_COMMIT,
            "conciliacion.entrada.tamano=20971520",
            ConfiguracionDePrueba.ENTRADA_FILAS,
            ConfiguracionDePrueba.ENTRADA_MIEMBROS,
            "conciliacion.entrada.zip.descomprimido=67108864",
            ConfiguracionDePrueba.ENTRADA_RELACION,
            "conciliacion.corrida.bloque=1000"
        })
@DisplayName("Medición de volumen (TSK-020; RNF-001, RNF-004, RNF-005)")
class MedicionDeVolumenTest {

    private static final Logger LOG = LoggerFactory.getLogger(MedicionDeVolumenTest.class);

    /** El volumen de RNF-004; se puede pedir otro con {@code -Dmedicion.vales}, y así los otros dos. */
    private static final int VALES = Integer.getInteger("medicion.vales", 72_000);

    private static final int VALES_CON_PARTIDA = Integer.getInteger("medicion.vales-con-partida", 48_000);
    private static final int PARTIDAS_SIN_VALE = Integer.getInteger("medicion.partidas-sin-vale", 5_000);
    private static final Duration MAXIMO_DE_LA_CORRIDA = Duration.ofMinutes(10);
    private static final Duration MAXIMO_DE_LA_CARGA = Duration.ofMinutes(2);
    private static final Duration ESPERA = Duration.ofMinutes(20);
    private static final LocalDate FECHA_CONTABLE = LocalDate.of(2026, 12, 3);

    @DynamicPropertySource
    static void baseDeDatos(DynamicPropertyRegistry registro) {
        BaseDeDatosDePrueba.registrar(registro);
    }

    @Autowired
    private IngestaService ingesta;

    @Autowired
    private CorridaService corridas;

    @Autowired
    private UsuarioQueryService usuarios;

    @Autowired
    private ExportacionService exportaciones;

    @Autowired
    private JdbcTemplate jdbc;

    private final List<String> medidas = new ArrayList<>();

    @Test
    @DisplayName("CP-RNF004-1 72.000 vales contra 53.000 cuentas por cobrar se concilian en 10 minutos o menos, y el"
            + " reporte se carga en menos de 2 (CP-RNF005-1); ningún archivo se parte (CP-RNF003-1)")
    void volumenMaximo() throws IOException {
        EscenarioDeConciliacion escenarios = new EscenarioDeConciliacion(ingesta, corridas, usuarios, jdbc);
        VolumenSintetico.Entrega entrega = VolumenSintetico.generar(
                Path.of(ConfiguracionDePrueba.RUTA_PACKS),
                ArchivosSinteticos.nuevoCorte(),
                ArchivosSinteticos.nuevaSemilla(),
                VALES,
                VALES_CON_PARTIDA,
                PARTIDAS_SIN_VALE);
        medidas.add("| Entrega | %d vales en 3 archivos; ZIP de %d KB |".formatted(entrega.vales(), kb(entrega.zip())));
        medidas.add("| Reporte | %d partidas; .xlsx de %d KB |".formatted(entrega.partidas(), kb(entrega.reporteBc())));

        long zip = medir("Recibir y validar la entrega", () -> escenarios.recibirEntrega(entrega.zip()));
        Duration carga = cronometrar(
                "Recibir, validar y cargar el reporte",
                () -> escenarios.cargarReporte("reporte-de-volumen.xlsx", entrega.reporteBc()));
        long corte = escenarios.corteDe(zip);
        Instant inicio = Instant.now();
        long corrida = medir("Corrida completa", () -> escenarios.conciliar(corte, ESPERA));
        Duration duracion = Duration.between(inicio, Instant.now());
        pasos(corrida);
        ArchivoGenerado archivo = medir(
                "Generar el archivo para el ERP",
                () -> exportaciones
                        .generar(
                                new Solicitud(corte, FECHA_CONTABLE, List.of(ExportacionService.PLANTILLA_CXC), true),
                                usuarios.idDelSistema())
                        .archivos()
                        .getFirst());
        escribir();

        assertThat(escenarios.estado(corrida)).isEqualTo("COMPLETADA");
        assertThat(jdbc.queryForMap(
                        "SELECT (resultados->>'cuadra_conteo')::boolean AND (resultados->>'cuadra_monto')::boolean"
                                + " AS cuadra, (resultados->'conteos'->>'total')::int AS total,"
                                + " (resultados->'conteos'->>'conciliadas')::int AS conciliadas,"
                                + " (resultados->'conteos'->>'errores_abiertos')::int AS errores"
                                + " FROM corridas WHERE id = ?",
                        corrida))
                .containsEntry("cuadra", true)
                .containsEntry("total", VALES)
                .containsEntry("conciliadas", VALES_CON_PARTIDA)
                .containsEntry("errores", VALES - VALES_CON_PARTIDA);
        assertThat(archivo.totalLineas()).isEqualTo(VALES_CON_PARTIDA);
        assertThat(carga).as("RNF-005").isLessThan(MAXIMO_DE_LA_CARGA);
        assertThat(duracion).as("RNF-004").isLessThanOrEqualTo(MAXIMO_DE_LA_CORRIDA);
    }

    /** Cuánto tardó cada paso del job de la corrida, según Spring Batch. */
    private void pasos(long corrida) {
        for (Map<String, Object> paso : jdbc.queryForList(
                "SELECT s.step_name AS paso,"
                        + " round(extract(epoch FROM (s.end_time - s.start_time))::numeric, 1) AS segundos,"
                        + " s.write_count AS escritos FROM batch_step_execution s"
                        + " JOIN batch_job_execution j ON j.job_execution_id = s.job_execution_id"
                        + " JOIN corridas c ON c.job_instance_id = j.job_instance_id"
                        + " WHERE c.id = ? ORDER BY s.step_execution_id",
                corrida)) {
            medidas.add("| Paso %s | %s s |".formatted(paso.get("paso"), paso.get("segundos")));
        }
    }

    private Duration cronometrar(String que, Supplier<?> accion) {
        Instant inicio = Instant.now();
        medir(que, accion);
        return Duration.between(inicio, Instant.now());
    }

    /** Ejecuta la acción y anota cuánto tardó y el pico de memoria de la JVM de la prueba mientras tanto. */
    private <T> T medir(String que, Supplier<T> accion) {
        List<MemoryPoolMXBean> zonas = ManagementFactory.getMemoryPoolMXBeans().stream()
                .filter(zona -> zona.getType() == MemoryType.HEAP)
                .toList();
        System.gc();
        zonas.forEach(MemoryPoolMXBean::resetPeakUsage);
        Instant inicio = Instant.now();
        T resultado = accion.get();
        long milisegundos = Duration.between(inicio, Instant.now()).toMillis();
        long pico =
                zonas.stream().mapToLong(zona -> zona.getPeakUsage().getUsed()).sum();
        String medida = "| %s | %d,%d s; pico de memoria de %d MB |"
                .formatted(que, milisegundos / 1000, milisegundos % 1000 / 100, pico >> 20);
        medidas.add(medida);
        LOG.info("MEDICION {}", medida);
        return resultado;
    }

    private void escribir() throws IOException {
        List<String> lineas = new ArrayList<>();
        lineas.add("| Qué | Resultado |");
        lineas.add("|---|---|");
        lineas.addAll(medidas);
        Files.write(Path.of("target", "medicion-de-volumen.md"), lineas, StandardCharsets.UTF_8);
    }

    private static int kb(byte[] contenido) {
        return contenido.length >> 10;
    }
}
