package com.veris.conciliacion.api.integracion.rendimiento;

import static com.veris.conciliacion.api.integracion.rendimiento.CampanaDeVolumen.centesimas;
import static com.veris.conciliacion.api.integracion.rendimiento.CampanaDeVolumen.comprobarElEquipo;
import static com.veris.conciliacion.api.integracion.rendimiento.CampanaDeVolumen.medir;
import static com.veris.conciliacion.api.integracion.rendimiento.CampanaDeVolumen.miles;
import static org.assertj.core.api.Assertions.assertThat;

import com.veris.conciliacion.api.integracion.BaseDeDatosDePrueba;
import com.veris.conciliacion.api.integracion.ConfiguracionDePrueba;
import com.veris.conciliacion.api.integracion.corrida.EscenarioDeConciliacion;
import com.veris.conciliacion.api.integracion.ingesta.ArchivosSinteticos;
import com.veris.conciliacion.api.integracion.rendimiento.CampanaDeVolumen.Ejecucion;
import com.veris.conciliacion.api.integracion.rendimiento.CampanaDeVolumen.Informe;
import com.veris.conciliacion.api.integracion.rendimiento.CampanaDeVolumen.Medida;
import com.veris.conciliacion.api.integracion.rendimiento.CampanaDeVolumen.Medido;
import com.veris.conciliacion.api.sinteticos.VolumenSintetico;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaService;
import com.veris.conciliacion.batch.aplicacion.corrida.Etapa;
import com.veris.conciliacion.batch.aplicacion.ingesta.EntradaArchivo;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaService;
import com.veris.conciliacion.batch.aplicacion.ingesta.OrigenArchivo;
import com.veris.conciliacion.batch.aplicacion.ingesta.ResultadoRecepcion;
import com.veris.conciliacion.batch.aplicacion.ingesta.TipoInsumo;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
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
 * Campaña 4 del PROMPT 22.2 (AP-345): la concurrencia, VOL-14, VOL-15, VOL-16 y VOL-18, según
 * {@code 12-PLAN-PRUEBAS-VOLUMEN.md} §6.4 y {@code 17-INFORME-PRUEBAS-CONCURRENCIA.md} §2. Deja sus cifras en
 * {@code target/campana-4/}. Son escenarios de laboratorio para ver cómo se degrada el sistema, no requisitos
 * (RNF-011, Q-52).
 *
 * <p>No corre con {@code mvn verify}: se pide con {@code -Drendimiento=true}, un escenario y un nivel por ejecución de
 * Maven ({@code -Dcampana.nivel}), para que cada nivel use un contenedor nuevo. Las operaciones se lanzan desde N
 * hilos que arrancan a la vez, contra los servicios de la aplicación, sin HTTP. Primero una sola, como referencia, y
 * después N a la vez, {@code campana.repeticiones} veces. Mientras tanto se muestrean cada 500 ms el pool de
 * conexiones, las sesiones que esperan un bloqueo y la memoria del equipo. Datos sintéticos.
 *
 * <p>Un error de una operación, también un {@code OutOfMemoryError}, se anota como resultado: es el límite que se busca.
 * Paran la prueba la ecuación que no cuadra, los duplicados, la memoria del equipo por encima del 90 % y otra base.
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
            ConfiguracionDePrueba.ENTRADA_RELACION
        })
@DisplayName("Campaña 4: concurrencia (PROMPT 22.2; VOL-14 a VOL-16 y VOL-18)")
class ConcurrenciaDeVolumenTest {

    private static final Logger LOG = LoggerFactory.getLogger(ConcurrenciaDeVolumenTest.class);

    private static final int NIVEL = Integer.getInteger("campana.nivel", 2);
    private static final int REPETICIONES = Integer.getInteger("campana.repeticiones", 3);

    /** El de {@code .env.example}, como en la campaña 2. */
    private static final int BLOQUE = 1_000;

    /** Las partidas con vale del reporte común de VOL-16: por debajo del límite de filas de una hoja. */
    private static final int PARTIDAS_CON_VALE_DEL_REPORTE = 60_000;

    private static final int FILAS_DEL_REPORTE = 65_000;
    private static final int PARTIDAS_SIN_VALE_DE_CADA = 5;
    private static final int PARTIDAS_SIN_VALE_POR_CADA = 72;

    /** VOL-15: cada reporte se genera con 3.000 vales, de los que 2.000 tienen su partida; el resto, sin vale. */
    private static final int VALES_DEL_REPORTE = 3_000;

    private static final int PARTIDAS_DE_VALES_DEL_REPORTE = 2_000;

    /** Tope de cada tanda (17-INFORME §2.3). */
    private static final Duration TOPE = Duration.ofMinutes(30);

    private static final Duration MUESTREO = Duration.ofMillis(500);
    private static final Path SALIDA = Path.of("target", "campana-4");
    private static final String EN_EJECUCION = "EN_EJECUCION";
    private static final String COMPLETADA = "COMPLETADA";
    private static final String ERROR = "error ";
    private static final String ABIERTO = "estado NOT IN ('RESUELTO_MATCH','RESUELTO_SOBRANTE','DESCARTADO')";

    @DynamicPropertySource
    static void baseDeDatos(DynamicPropertyRegistry registro) {
        BaseDeDatosDePrueba.registrar(registro);
        registro.add("conciliacion.corrida.bloque", () -> BLOQUE);
    }

    @Autowired
    private IngestaService ingesta;

    @Autowired
    private CorridaService corridas;

    @Autowired
    private UsuarioQueryService usuarios;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private DataSource fuente;

    private EscenarioDeConciliacion escenarios;

    /** Lo que hizo una operación en su hilo: cuánto tardó y cómo terminó, o la clase del error que la detuvo. */
    private record Hecho(long milisegundos, String resultado) {}

    /** Lo más alto que se vio mientras trabajaba una tanda. */
    private record Muestras(
            int conexionesActivas,
            int esperandoConexion,
            int esperandoBloqueo,
            int bloqueosNoConcedidos,
            long equipo) {}

    /** N operaciones a la vez: lo que hizo cada una, cuánto tardó el conjunto con su memoria, y lo que se vio. */
    private record Tanda(List<Hecho> hechos, Medida medida, Muestras muestras) {}

    /** Una corrida terminada: su estado, cuánto tardó según la base, y el motivo si falló. */
    private record Corrida(long id, String estado, long milisegundos, String motivo) {}

    @BeforeEach
    void comprobarQueEsLaBaseDelContenedor() {
        CampanaDeVolumen.comprobarQueEsLaBaseDelContenedor(jdbc);
        comprobarElEquipo(SALIDA);
        escenarios = new EscenarioDeConciliacion(ingesta, corridas, usuarios, jdbc);
    }

    @Test
    @DisplayName("VOL-14 Entregas a la vez: recepción y validación de N entregas de 9.000 vales")
    void vol14Entregas() throws IOException {
        int vales = Integer.getInteger("campana.vales", 9_000);
        Informe informe = informe("VOL-14", "entregas de %s vales, recibidas y validadas".formatted(miles(vales)));
        List<Tanda> tandas = new ArrayList<>();
        try {
            byte[] sola = entrega(vales);
            tandas.add(fila(informe, "1 (referencia)", aLaVez(1, i -> recibirYValidar(sola))));
            for (int n = 1; n <= REPETICIONES; n++) {
                List<byte[]> entregas =
                        IntStream.range(0, NIVEL).mapToObj(i -> entrega(vales)).toList();
                tandas.add(fila(informe, NIVEL + " (" + n + ")", aLaVez(NIVEL, i -> recibirYValidar(entregas.get(i)))));
            }
            informe.nota("Lo esperado: cada entrega queda `VALIDADO`.");
        } finally {
            informe.escribir();
        }
        comprobarLaMemoriaDelEquipo(tandas);
    }

    @Test
    @DisplayName("VOL-15 Reportes a la vez: recepción, validación y carga de N reportes de 10.000 filas")
    void vol15Reportes() throws IOException {
        int filas = Integer.getInteger("campana.filas", 10_000);
        Informe informe =
                informe("VOL-15", "reportes de %s filas, recibidos, validados y cargados".formatted(miles(filas)));
        List<Tanda> tandas = new ArrayList<>();
        List<String> vigentes = new ArrayList<>();
        try {
            byte[] solo = reporte(filas);
            tandas.add(fila(informe, "1 (referencia)", aLaVez(1, i -> cargarReporte(solo))));
            vigentes.add("referencia: " + cargasVigentes());
            for (int n = 1; n <= REPETICIONES; n++) {
                List<byte[]> reportes =
                        IntStream.range(0, NIVEL).mapToObj(i -> reporte(filas)).toList();
                tandas.add(fila(informe, NIVEL + " (" + n + ")", aLaVez(NIVEL, i -> cargarReporte(reportes.get(i)))));
                vigentes.add(n + ": " + cargasVigentes());
            }
            informe.nota("Lo esperado (17-INFORME §2.4): cada reporte se carga o se rechaza de forma controlada, sin"
                    + " cambiar su estado, y al final hay **una sola** carga vigente. Cada subida va entera con el"
                    + " candado de la carga, como por el panel (HV-09; AP-358): `CargaEnCurso` no registra nada y por"
                    + " HTTP es un 409 `CARGA_EN_CURSO`. Cargas vigentes tras cada tanda: "
                    + String.join("; ", vigentes) + ".");
        } finally {
            informe.escribir();
        }
        comprobarLaMemoriaDelEquipo(tandas);
    }

    @Test
    @DisplayName("VOL-16 Corridas de cortes distintos a la vez: N preparaciones y N conciliaciones")
    void vol16Corridas() throws IOException {
        int vales = Integer.getInteger("campana.vales", 24_000);
        Informe informe = informe(
                "VOL-16-" + vales / 1_000 + "k",
                "corridas de %s vales por corte, de cortes distintos con un solo reporte vigente"
                        .formatted(miles(vales)));
        informe.cabecera(
                "Tanda",
                "Etapa",
                "El conjunto",
                "Cada corrida: mediana (mín. a máx.)",
                "Pico de heap",
                "Conexiones activas / esperando (máx.)",
                "Sesiones esperando un bloqueo (máx.)",
                "Memoria del equipo (máx.)",
                "Resultado",
                "¿Correcto?");
        List<Tanda> tandas = new ArrayList<>();
        List<String> paradas = new ArrayList<>();
        try {
            corridasALaVez(informe, "1 (referencia)", 1, vales, tandas, paradas);
            for (int n = 1; n <= REPETICIONES; n++) {
                corridasALaVez(informe, NIVEL + " (" + n + ")", NIVEL, vales, tandas, paradas);
            }
            informe.nota("Reporte común: las partidas con vale de todos los cortes, hasta %s, y unas %s sin vale. Con"
                            .formatted(miles(PARTIDAS_CON_VALE_DEL_REPORTE), miles(vales * 5L / 72))
                    + " muchos cortes, cada uno tiene menos partidas que dos tercios de sus vales. Cada corrida, de"
                    + " `iniciada_at` a `finalizada_at`. Correcto: la conciliación cuadra, sus conteos coinciden con la"
                    + " entrada y ningún vale tiene un cruce vivo y un error abierto a la vez.");
        } finally {
            informe.escribir();
        }
        comprobarLaMemoriaDelEquipo(tandas);
        assertThat(paradas).as("Parada: ecuación que no cuadra o duplicados").isEmpty();
    }

    @Test
    @DisplayName("VOL-18 La misma entrega a la vez: solo una se registra y las demás reciben un resultado controlado")
    void vol18MismaEntrega() throws IOException {
        int vales = Integer.getInteger("campana.vales", 9_000);
        Informe informe = informe("VOL-18", "la misma entrega de %s vales, recibida".formatted(miles(vales)));
        List<Tanda> tandas = new ArrayList<>();
        List<String> registradas = new ArrayList<>();
        try {
            for (int n = 1; n <= REPETICIONES; n++) {
                byte[] misma = entrega(vales);
                Tanda tanda = fila(informe, NIVEL + " (" + n + ")", aLaVez(NIVEL, i -> recibir(misma)));
                tandas.add(tanda);
                registradas.add(n + ": " + registradasConLaHuella(misma));
            }
            informe.nota("Lo esperado (17-INFORME §2.4): **un solo** archivo registrado con la huella de la entrega, y"
                    + " las demás con un resultado controlado (`Duplicado`): si chocan con la huella única al registrarse,"
                    + " se busca el original en una transacción nueva (HV-10; AP-358). Archivos registrados con la huella"
                    + " tras cada tanda: " + String.join("; ", registradas) + ".");
        } finally {
            informe.escribir();
        }
        comprobarLaMemoriaDelEquipo(tandas);
    }

    // Las operaciones

    private String recibirYValidar(byte[] zip) {
        ResultadoRecepcion recibida = recibirArchivo("entrega.zip", TipoInsumo.LIQUIDACION, zip);
        if (recibida instanceof ResultadoRecepcion.Recibido archivo) {
            return ingesta.validar(archivo.archivoId()).name();
        }
        return recibida.getClass().getSimpleName();
    }

    private String recibir(byte[] zip) {
        return recibirArchivo("entrega.zip", TipoInsumo.LIQUIDACION, zip)
                .getClass()
                .getSimpleName();
    }

    /** Como la subida por el panel: recepción, validación y carga, con el candado de la carga (HV-09; AP-358). */
    private String cargarReporte(byte[] reporte) {
        try {
            return ingesta.conLaCargaDelReporte(() -> recibirValidarYCargar(reporte));
        } catch (IngestaService.CargaEnCurso e) {
            // Otra carga está en curso: no se registra nada y se puede volver a subir
            return "CargaEnCurso, sin registrar";
        }
    }

    private String recibirValidarYCargar(byte[] reporte) {
        ResultadoRecepcion recibido = recibirArchivo("reporte.xlsx", TipoInsumo.PARTIDAS_ABIERTAS_ERP, reporte);
        if (!(recibido instanceof ResultadoRecepcion.Recibido archivo)) {
            return recibido.getClass().getSimpleName();
        }
        String validado = ingesta.validar(archivo.archivoId()).name();
        if (!validado.equals("VALIDADO")) {
            return validado;
        }
        return ingesta.cargarReporteErp(archivo.archivoId()).name();
    }

    private ResultadoRecepcion recibirArchivo(String nombre, TipoInsumo tipo, byte[] contenido) {
        return ingesta.recibir(new EntradaArchivo(
                nombre,
                OrigenArchivo.CARGA_MANUAL,
                tipo,
                tipo.usaPackComun() ? null : EscenarioDeConciliacion.DINERS,
                usuarios.idDelSistema(),
                new ByteArrayInputStream(contenido)));
    }

    // VOL-16

    /**
     * Prepara N cortes con sus entregas y un reporte común, sin medirlo, y lanza a la vez sus N preparaciones y después
     * sus N conciliaciones.
     */
    private void corridasALaVez(
            Informe informe, String tanda, int cuantas, int vales, List<Tanda> tandas, List<String> paradas) {
        int conPartida = Math.min(vales * 2 / 3, PARTIDAS_CON_VALE_DEL_REPORTE / cuantas);
        int sinVale = Math.min(
                vales * PARTIDAS_SIN_VALE_DE_CADA / PARTIDAS_SIN_VALE_POR_CADA,
                FILAS_DEL_REPORTE - cuantas * conPartida);
        List<LocalDate> fechas = IntStream.range(0, cuantas)
                .mapToObj(i -> ArchivosSinteticos.nuevoCorte())
                .toList();
        VolumenSintetico.Varias varias = VolumenSintetico.generarVarias(
                Path.of(ConfiguracionDePrueba.RUTA_PACKS),
                fechas,
                ArchivosSinteticos.nuevaSemilla(),
                vales,
                conPartida,
                sinVale);
        List<Long> cortes = new ArrayList<>();
        for (byte[] zip : varias.entregas()) {
            cortes.add(escenarios.corteDe(escenarios.recibirEntrega(zip)));
        }
        escenarios.cargarReporte("reporte-comun.xlsx", varias.reporteBc());

        List<Corrida> preparaciones = new ArrayList<>();
        Tanda preparacion = aLaVez(cuantas, i -> lanzar(cortes.get(i), Etapa.PREPARAR), hechos -> {
            preparaciones.addAll(esperarTodas(hechos));
        });
        tandas.add(preparacion);
        filaDeCorridas(informe, tanda, "Preparación", preparacion, preparaciones, "—");

        cortes.forEach(escenarios::darPorPagadas);
        List<Corrida> conciliaciones = new ArrayList<>();
        Tanda conciliacion = aLaVez(cuantas, i -> lanzar(cortes.get(i), Etapa.CONCILIAR), hechos -> {
            conciliaciones.addAll(esperarTodas(hechos));
        });
        tandas.add(conciliacion);
        List<String> problemas = new ArrayList<>();
        for (int i = 0; i < cortes.size(); i++) {
            String problema = comprobarCorte(cortes.get(i), conciliaciones, vales, conPartida);
            if (!problema.isEmpty()) {
                problemas.add("corte " + cortes.get(i) + ": " + problema);
            }
        }
        filaDeCorridas(
                informe,
                tanda,
                "Conciliación",
                conciliacion,
                conciliaciones,
                problemas.isEmpty() ? "Sí" : "**No**: " + String.join("; ", problemas));
        problemas.stream()
                .filter(problema -> problema.contains("no cuadra") || problema.contains("duplicad"))
                .forEach(paradas::add);
    }

    private String lanzar(long corte, Etapa etapa) {
        return Long.toString(corridas.lanzar(EscenarioDeConciliacion.DINERS, corte, etapa, usuarios.idDelSistema())
                .corridaId());
    }

    /** Espera a que terminen las corridas lanzadas, consultando sus estados juntos cada 500 ms, como mucho 30 min. */
    private List<Corrida> esperarTodas(List<Hecho> hechos) {
        List<Long> ids = hechos.stream()
                .filter(hecho -> !hecho.resultado().startsWith(ERROR))
                .map(hecho -> Long.parseLong(hecho.resultado()))
                .toList();
        Instant limite = Instant.now().plus(TOPE);
        while (!ids.isEmpty() && enEjecucion(ids) > 0 && Instant.now().isBefore(limite)) {
            dormir(MUESTREO);
        }
        return ids.stream().map(this::corrida).toList();
    }

    private int enEjecucion(List<Long> ids) {
        Integer cuantas = jdbc.queryForObject(
                "SELECT count(*) FROM corridas WHERE id = ANY(?) AND estado = ?",
                Integer.class,
                ids.toArray(Long[]::new),
                EN_EJECUCION);
        return cuantas == null ? 0 : cuantas;
    }

    private Corrida corrida(long id) {
        return jdbc.queryForObject(
                "SELECT estado, coalesce(round(extract(epoch FROM (coalesce(finalizada_at, now()) - iniciada_at))"
                        + " * 1000), 0)::bigint AS ms, coalesce(resultados->>'motivo_fallo', '') AS motivo"
                        + " FROM corridas WHERE id = ?",
                (fila, n) -> new Corrida(id, fila.getString("estado"), fila.getLong("ms"), fila.getString("motivo")),
                id);
    }

    /** Lo que no está bien en el corte tras su conciliación; vacío si todo está bien. */
    private String comprobarCorte(long corte, List<Corrida> conciliaciones, int vales, int conPartida) {
        List<Map<String, Object>> filas = jdbc.queryForList(
                "SELECT c.id, c.estado,"
                        + " coalesce((c.resultados->>'cuadra_conteo')::boolean AND (c.resultados->>'cuadra_monto')::boolean,"
                        + "   false) AS cuadra,"
                        + " (c.resultados->'conteos'->>'total')::int AS total,"
                        + " (c.resultados->'conteos'->>'conciliadas')::int AS conciliadas,"
                        + " (SELECT count(*) FROM matches m JOIN transacciones_canonicas t ON t.id = m.transaccion_id"
                        + "   WHERE t.corte_id = ? AND m.estado IN ('PROPUESTO','CONFIRMADO')) AS vivos,"
                        + " (SELECT count(*) FROM errores_conciliacion WHERE corte_id = ? AND " + ABIERTO
                        + ") AS abiertos,"
                        + " (SELECT count(*) FROM errores_conciliacion e JOIN matches m"
                        + "   ON m.transaccion_id = e.transaccion_id AND m.estado IN ('PROPUESTO','CONFIRMADO')"
                        + "   WHERE e.corte_id = ? AND e." + ABIERTO + ") AS ambos"
                        + " FROM corridas c WHERE c.corte_id = ? AND c.tipo = 'CONCILIACION'"
                        + " ORDER BY c.id DESC LIMIT 1",
                corte,
                corte,
                corte,
                corte);
        if (filas.isEmpty()) {
            // La preparación del corte no terminó: su conciliación no se pudo lanzar
            return "sin conciliación: la preparación no terminó";
        }
        Map<String, Object> fila = filas.getFirst();
        long id = ((Number) fila.get("id")).longValue();
        if (conciliaciones.stream().noneMatch(corrida -> corrida.id() == id)) {
            return "sin conciliación de esta tanda";
        }
        if (!COMPLETADA.equals(fila.get("estado"))) {
            return "conciliación " + fila.get("estado");
        }
        List<String> problemas = new ArrayList<>();
        if (!Boolean.TRUE.equals(fila.get("cuadra"))) {
            problemas.add("no cuadra");
        }
        if (((Number) fila.get("ambos")).longValue() > 0) {
            problemas.add("vales con cruce y con error: duplicados");
        }
        Map<String, Long> esperado = Map.of(
                "total",
                (long) vales,
                "conciliadas",
                (long) conPartida,
                "vivos",
                (long) conPartida,
                "abiertos",
                (long) vales - conPartida);
        esperado.forEach((clave, valor) -> {
            Object visto = fila.get(clave);
            if (visto == null || ((Number) visto).longValue() != valor) {
                problemas.add(clave + " " + visto + " en lugar de " + valor);
            }
        });
        return String.join(", ", problemas);
    }

    // Lanzar a la vez y observar

    private Tanda aLaVez(int cuantas, IntFunction<String> operacion) {
        return aLaVez(cuantas, operacion, hechos -> {});
    }

    /**
     * Lanza N operaciones que arrancan a la vez, cada una en su hilo, y espera a que terminen o fallen, como mucho 30
     * minutos. Después hace lo que se pida con lo que hicieron, dentro de la misma medida.
     */
    private Tanda aLaVez(int cuantas, IntFunction<String> operacion, Consumer<List<Hecho>> despues) {
        CyclicBarrier salida = new CyclicBarrier(cuantas);
        try (Muestreo muestreo =
                new Muestreo(fuente.unwrap(HikariDataSource.class).getHikariPoolMXBean())) {
            Medido<List<Hecho>> medido = medir(cuantas + " a la vez", () -> {
                ExecutorService hilos = Executors.newFixedThreadPool(cuantas);
                try {
                    List<Future<Hecho>> futuros = IntStream.range(0, cuantas)
                            .mapToObj(i -> hilos.submit(() -> hacer(salida, i, operacion)))
                            .toList();
                    List<Hecho> hechos = new ArrayList<>();
                    for (Future<Hecho> futuro : futuros) {
                        hechos.add(esperar(futuro));
                    }
                    despues.accept(hechos);
                    return hechos;
                } finally {
                    hilos.shutdownNow();
                }
            });
            return new Tanda(medido.valor(), medido.medida(), muestreo.detener());
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Hecho hacer(CyclicBarrier salida, int orden, IntFunction<String> operacion) throws Exception {
        salida.await();
        Instant inicio = Instant.now();
        String resultado;
        try {
            resultado = operacion.apply(orden);
        } catch (Throwable error) {
            // El límite que se busca: se anota la clase, sin el texto, que podría traer datos del archivo
            LOG.warn("MEDICION la operación {} terminó con error", orden, error);
            resultado = ERROR + describir(error);
        }
        return new Hecho(Duration.between(inicio, Instant.now()).toMillis(), resultado);
    }

    private static Hecho esperar(Future<Hecho> futuro) {
        try {
            return futuro.get(TOPE.toMinutes(), TimeUnit.MINUTES);
        } catch (TimeoutException e) {
            futuro.cancel(true);
            return new Hecho(TOPE.toMillis(), ERROR + "más de 30 min");
        } catch (ExecutionException e) {
            return new Hecho(0, ERROR + describir(e.getCause()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    /** La clase del error y la de su causa más profunda, sin sus textos. */
    private static String describir(Throwable error) {
        Throwable raiz = error;
        for (int nivel = 0; raiz.getCause() != null && raiz.getCause() != raiz && nivel < 20; nivel++) {
            raiz = raiz.getCause();
        }
        return error.getClass().getSimpleName()
                + (raiz == error ? "" : " (causa: " + raiz.getClass().getSimpleName() + ")");
    }

    /** Muestrea cada 500 ms el pool de la aplicación, las sesiones y bloqueos de la base, y la memoria del equipo. */
    private static final class Muestreo implements AutoCloseable {

        private final HikariPoolMXBean pool;
        private final Connection administracion;
        private final ScheduledExecutorService reloj = Executors.newSingleThreadScheduledExecutor();
        private final AtomicInteger activas = new AtomicInteger();
        private final AtomicInteger esperando = new AtomicInteger();
        private final AtomicInteger enBloqueo = new AtomicInteger();
        private final AtomicInteger noConcedidos = new AtomicInteger();
        private final AtomicLong equipo = new AtomicLong();

        Muestreo(HikariPoolMXBean pool) throws SQLException {
            this.pool = pool;
            this.administracion = BaseDeDatosDePrueba.conexionDeAdministracion();
            reloj.scheduleAtFixedRate(this::muestrear, 0, MUESTREO.toMillis(), TimeUnit.MILLISECONDS);
        }

        private void muestrear() {
            activas.accumulateAndGet(pool.getActiveConnections(), Math::max);
            esperando.accumulateAndGet(pool.getThreadsAwaitingConnection(), Math::max);
            try (Statement orden = administracion.createStatement();
                    ResultSet fila = orden.executeQuery("SELECT (SELECT count(*) FROM pg_stat_activity"
                            + " WHERE datname = current_database() AND wait_event_type = 'Lock') AS en_bloqueo,"
                            + " (SELECT count(*) FROM pg_locks WHERE NOT granted) AS no_concedidos")) {
                fila.next();
                enBloqueo.accumulateAndGet(fila.getInt("en_bloqueo"), Math::max);
                noConcedidos.accumulateAndGet(fila.getInt("no_concedidos"), Math::max);
                equipo.accumulateAndGet(CampanaDeVolumen.memoriaEnUsoDelEquipo(), Math::max);
            } catch (SQLException | IOException e) {
                LOG.info("MEDICION muestreo sin dato: {}", e.getClass().getSimpleName());
            }
        }

        Muestras detener() {
            reloj.shutdownNow();
            return new Muestras(activas.get(), esperando.get(), enBloqueo.get(), noConcedidos.get(), equipo.get());
        }

        @Override
        public void close() throws SQLException {
            reloj.shutdownNow();
            administracion.close();
        }
    }

    // Datos

    private static byte[] entrega(int vales) {
        return VolumenSintetico.generar(
                        Path.of(ConfiguracionDePrueba.RUTA_PACKS),
                        ArchivosSinteticos.nuevoCorte(),
                        ArchivosSinteticos.nuevaSemilla(),
                        vales,
                        vales * 2 / 3,
                        vales * PARTIDAS_SIN_VALE_DE_CADA / PARTIDAS_SIN_VALE_POR_CADA)
                .zip();
    }

    private static byte[] reporte(int filas) {
        return VolumenSintetico.generar(
                        Path.of(ConfiguracionDePrueba.RUTA_PACKS),
                        ArchivosSinteticos.nuevoCorte(),
                        ArchivosSinteticos.nuevaSemilla(),
                        VALES_DEL_REPORTE,
                        PARTIDAS_DE_VALES_DEL_REPORTE,
                        filas - PARTIDAS_DE_VALES_DEL_REPORTE)
                .reporteBc();
    }

    private String cargasVigentes() {
        Integer cargas = jdbc.queryForObject(
                "SELECT count(DISTINCT archivo_id) FROM partidas_abiertas_erp WHERE vigente", Integer.class);
        return cargas == null ? "0" : cargas.toString();
    }

    private String registradasConLaHuella(byte[] contenido) {
        Integer registradas = jdbc.queryForObject(
                "SELECT count(*) FROM archivos_ingestados WHERE hash_sha256 = ? AND estado <> 'ANULADO'",
                Integer.class,
                huella(contenido));
        return registradas == null ? "0" : registradas.toString();
    }

    private static String huella(byte[] contenido) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(contenido));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    // El informe

    private static Informe informe(String escenario, String que) {
        Informe informe = new Informe(
                SALIDA,
                escenario + "-n" + NIVEL,
                "Nivel: %d a la vez, %s. Repeticiones: %d, tras una sola como referencia. Pool de Hikari por omisión"
                                .formatted(NIVEL, que, REPETICIONES)
                        + " (10 conexiones, 30 s de espera). Bloque de la corrida: " + miles(BLOQUE) + ".");
        if (!escenario.startsWith("VOL-16")) {
            informe.cabecera(
                    "Tanda",
                    "El conjunto",
                    "Cada una: mediana (mín. a máx.)",
                    "Pico de heap",
                    "Conexiones activas / esperando (máx.)",
                    "Sesiones esperando un bloqueo (máx.)",
                    "Memoria del equipo (máx.)",
                    "Resultado");
        }
        return informe;
    }

    private static Tanda fila(Informe informe, String tanda, Tanda medida) {
        informe.fila(
                tanda,
                centesimas(medida.medida().milisegundos()) + " s",
                cadaUna(medida.hechos().stream().map(Hecho::milisegundos).toList()),
                medida.medida().picoMb() + " MB",
                medida.muestras().conexionesActivas() + " / "
                        + medida.muestras().esperandoConexion(),
                Integer.toString(medida.muestras().esperandoBloqueo()),
                medida.muestras().equipo() + " %",
                resultados(medida.hechos().stream().map(Hecho::resultado).toList()));
        anotar(informe, tanda, medida, "cada una ms", "");
        return medida;
    }

    private static void filaDeCorridas(
            Informe informe, String tanda, String etapa, Tanda medida, List<Corrida> terminadas, String correcto) {
        List<String> estados = new ArrayList<>();
        medida.hechos().stream()
                .map(Hecho::resultado)
                .filter(resultado -> resultado.startsWith(ERROR))
                .forEach(estados::add);
        terminadas.forEach(corrida -> estados.add(
                corrida.motivo().isEmpty() ? corrida.estado() : corrida.estado() + ": " + corrida.motivo()));
        informe.fila(
                tanda,
                etapa,
                centesimas(medida.medida().milisegundos()) + " s",
                cadaUna(terminadas.stream().map(Corrida::milisegundos).toList()),
                medida.medida().picoMb() + " MB",
                medida.muestras().conexionesActivas() + " / "
                        + medida.muestras().esperandoConexion(),
                Integer.toString(medida.muestras().esperandoBloqueo()),
                medida.muestras().equipo() + " %",
                resultados(estados),
                correcto);
        anotar(
                informe,
                tanda + " " + etapa,
                medida,
                "lanzar ms",
                terminadas.stream()
                        .map(corrida -> Long.toString(corrida.milisegundos()))
                        .collect(Collectors.joining(",")));
    }

    private static void anotar(Informe informe, String tanda, Tanda medida, String operacion, String corridasMs) {
        Map<String, String> datos = new LinkedHashMap<>();
        datos.put(
                operacion,
                medida.hechos().stream()
                        .map(hecho -> Long.toString(hecho.milisegundos()))
                        .collect(Collectors.joining(",")));
        if (!corridasMs.isEmpty()) {
            datos.put("cada corrida ms", corridasMs);
        }
        datos.put("muestras", medida.muestras().toString());
        informe.anotar(medida.hechos().size(), new Ejecucion(Map.of(tanda, medida.medida()), datos));
    }

    private static String cadaUna(List<Long> milisegundos) {
        if (milisegundos.isEmpty()) {
            return "—";
        }
        List<Long> orden = milisegundos.stream().sorted().toList();
        long mediana = orden.get((orden.size() - 1) / 2);
        return orden.size() == 1
                ? centesimas(mediana) + " s"
                : "%s s (%s a %s)"
                        .formatted(centesimas(mediana), centesimas(orden.getFirst()), centesimas(orden.getLast()));
    }

    private static String resultados(List<String> resultados) {
        Map<String, Long> cuantos = new TreeMap<>(
                resultados.stream().collect(Collectors.groupingBy(resultado -> resultado, Collectors.counting())));
        return cuantos.entrySet().stream()
                .map(entrada -> entrada.getValue() + " × " + entrada.getKey())
                .collect(Collectors.joining("; "));
    }

    /** Parada: más del 90 % de la memoria del equipo en uso durante alguna tanda. */
    private static void comprobarLaMemoriaDelEquipo(List<Tanda> tandas) {
        assertThat(tandas.stream()
                        .mapToLong(tanda -> tanda.muestras().equipo())
                        .max()
                        .orElse(0))
                .as("Parada: más del 90 % de la memoria del equipo en uso")
                .isLessThanOrEqualTo(CampanaDeVolumen.MEMORIA_MAXIMA_PORCENTAJE);
    }

    private static void dormir(Duration duracion) {
        try {
            Thread.sleep(duracion);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
