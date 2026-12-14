package com.veris.conciliacion.api.integracion;

import com.github.dockerjava.api.DockerClient;
import com.github.dockerjava.api.command.InspectContainerResponse;
import java.io.IOException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * PostgreSQL real para las pruebas, en la versión exacta del stack (DEC-005), compartido por todas las pruebas de
 * la misma ejecución (P-04).
 *
 * <p>Crea los roles y el esquema como lo haría quien administra la base de datos (DEC-013 §2.2). Las contraseñas
 * son aleatorias y solo existen mientras vive el contenedor: no hay ninguna credencial en el repositorio.
 */
public final class BaseDeDatosDePrueba {

    public static final String IMAGEN = "postgres:18.7";
    public static final String ROL_DUENO = "conciliacion_owner";
    public static final String ROL_APLICACION = "conciliacion_app";
    public static final String ROL_LECTURA = "conciliacion_lectura";

    private static final String BASE = "conciliacion";
    private static final String CLAVE_DUENO = UUID.randomUUID().toString();
    private static final String CLAVE_APLICACION = UUID.randomUUID().toString();
    private static final String CLAVE_LECTURA = UUID.randomUUID().toString();

    /**
     * Solo si se pide (HV-08; AP-343): el contenedor carga {@code pg_stat_statements} para medir cuánto tarda cada
     * sentencia. Sin la propiedad, el contenedor es el de siempre. Antes del contenedor, que la usa al arrancar.
     */
    private static final String MEDICION = "medicion.consultas";

    private static final boolean MEDIR_SENTENCIAS = Boolean.getBoolean(MEDICION);

    private static final PostgreSQLContainer CONTENEDOR = arrancar();

    private BaseDeDatosDePrueba() {}

    /** Las propiedades de Spring: la aplicación con su rol y Flyway con el rol dueño. */
    public static Map<String, String> propiedades() {
        return Map.of(
                "spring.datasource.url", CONTENEDOR.getJdbcUrl(),
                "spring.datasource.username", ROL_APLICACION,
                "spring.datasource.password", CLAVE_APLICACION,
                "spring.flyway.user", ROL_DUENO,
                "spring.flyway.password", CLAVE_DUENO);
    }

    /** Para {@code @DynamicPropertySource}. */
    public static void registrar(DynamicPropertyRegistry registro) {
        propiedades().forEach((clave, valor) -> registro.add(clave, () -> valor));
    }

    /** Las mismas propiedades como argumentos de línea de órdenes, para arrancar la aplicación como lo hace main. */
    public static String[] comoArgumentos() {
        return propiedades().entrySet().stream()
                .map(e -> "--" + e.getKey() + "=" + e.getValue())
                .toArray(String[]::new);
    }

    /** Una conexión con el rol de lectura, para comprobar sus permisos. */
    public static Connection conexionDeLectura() throws SQLException {
        return DriverManager.getConnection(CONTENEDOR.getJdbcUrl(), ROL_LECTURA, CLAVE_LECTURA);
    }

    /** Una conexión con el rol dueño: para la historia sintética de una medición y el VACUUM de sus tablas. */
    public static Connection conexionDelDueno() throws SQLException {
        return DriverManager.getConnection(CONTENEDOR.getJdbcUrl(), ROL_DUENO, CLAVE_DUENO);
    }

    /**
     * Solo para las campañas 3 y 5 del PROMPT 22.2 (AP-346): lo que este contenedor ha escrito en su registro, para leer
     * las sentencias de la aplicación con sus parámetros mientras {@code log_min_duration_statement} es 0.
     */
    public static String registros() {
        return CONTENEDOR.getLogs();
    }

    /**
     * Solo para la campaña 5 del PROMPT 22.2 (AP-346): ejecuta una orden dentro de este contenedor, como la copia lógica
     * con {@code pg_dump}, y devuelve su código de salida.
     */
    public static int ejecutarEnElContenedor(String... orden) throws IOException, InterruptedException {
        return CONTENEDOR.execInContainer(orden).getExitCode();
    }

    /** Quien administra este contenedor y su base, para las órdenes dentro de él. */
    public static String administrador() {
        return CONTENEDOR.getUsername();
    }

    /** El contenedor de esta ejecución, para comprobarlo antes de provocarle un fallo. */
    public record Contenedor(String id, String imagen, String nombre, boolean deTestcontainers) {}

    public static Contenedor contenedor() {
        InspectContainerResponse info = CONTENEDOR.getContainerInfo();
        return new Contenedor(
                CONTENEDOR.getContainerId(),
                info.getConfig().getImage(),
                info.getName(),
                "true".equals(info.getConfig().getLabels().get("org.testcontainers")));
    }

    /**
     * Solo para la recuperación de la campaña 2 del PROMPT 22.2 (VOL-09; AP-342): corta las sesiones de un rol en este
     * contenedor, como lo haría quien administra la base de datos.
     *
     * @return cuántas sesiones cortó
     */
    public static int cortarSesiones(String rol) throws SQLException {
        try (Connection conexion = DriverManager.getConnection(
                        CONTENEDOR.getJdbcUrl(), CONTENEDOR.getUsername(), CONTENEDOR.getPassword());
                PreparedStatement orden = conexion.prepareStatement(
                        "SELECT count(*) FILTER (WHERE pg_terminate_backend(pid)) FROM pg_stat_activity"
                                + " WHERE usename = ? AND datname = current_database()")) {
            orden.setString(1, rol);
            try (ResultSet fila = orden.executeQuery()) {
                fila.next();
                return fila.getInt(1);
            }
        }
    }

    /**
     * Solo para la campaña 4 del PROMPT 22.2 (AP-345): una conexión de quien administra este contenedor, fuera del pool
     * de la aplicación, para muestrear sus sesiones y bloqueos mientras trabajan las demás.
     */
    public static Connection conexionDeAdministracion() throws SQLException {
        return DriverManager.getConnection(CONTENEDOR.getJdbcUrl(), CONTENEDOR.getUsername(), CONTENEDOR.getPassword());
    }

    /** Solo para VOL-09 (AP-342): congela este contenedor el tiempo pedido y lo reanuda, pase lo que pase. */
    public static void pausar(Duration duracion) throws InterruptedException {
        DockerClient docker = DockerClientFactory.instance().client();
        docker.pauseContainerCmd(CONTENEDOR.getContainerId()).exec();
        try {
            Thread.sleep(duracion);
        } finally {
            docker.unpauseContainerCmd(CONTENEDOR.getContainerId()).exec();
        }
    }

    /** Una sentencia de la aplicación, sin sus valores, y cuánto tardó en la base, en milisegundos. */
    public record Sentencia(String texto, long veces, long maximoMs, long totalMs) {}

    /** Solo para HV-08 (AP-343): empieza a contar de cero el tiempo de cada sentencia. */
    public static void reiniciarSentencias() throws SQLException {
        exigirMedicion();
        try (Connection conexion = DriverManager.getConnection(
                        CONTENEDOR.getJdbcUrl(), CONTENEDOR.getUsername(), CONTENEDOR.getPassword());
                Statement orden = conexion.createStatement()) {
            orden.execute("SELECT pg_stat_statements_reset()");
        }
    }

    /**
     * Solo para HV-08 (AP-343): las sentencias del rol de la aplicación que más tardaron en una sola ejecución. Su texto
     * viene sin valores: PostgreSQL los cambia por {@code $1}, {@code $2}…
     */
    public static List<Sentencia> sentenciasMasLargas(int cuantas) throws SQLException {
        exigirMedicion();
        List<Sentencia> sentencias = new ArrayList<>();
        try (Connection conexion = DriverManager.getConnection(
                        CONTENEDOR.getJdbcUrl(), CONTENEDOR.getUsername(), CONTENEDOR.getPassword());
                PreparedStatement orden =
                        conexion.prepareStatement("SELECT s.query, s.calls, ceil(s.max_exec_time)::bigint AS maximo,"
                                + " ceil(s.total_exec_time)::bigint AS total FROM pg_stat_statements s"
                                + " JOIN pg_roles r ON r.oid = s.userid"
                                + " WHERE r.rolname = ? AND s.dbid = (SELECT oid FROM pg_database"
                                + " WHERE datname = current_database())"
                                + " ORDER BY s.max_exec_time DESC LIMIT ?")) {
            orden.setString(1, ROL_APLICACION);
            orden.setInt(2, cuantas);
            try (ResultSet fila = orden.executeQuery()) {
                while (fila.next()) {
                    sentencias.add(new Sentencia(
                            fila.getString("query"),
                            fila.getLong("calls"),
                            fila.getLong("maximo"),
                            fila.getLong("total")));
                }
            }
        }
        return sentencias;
    }

    private static void exigirMedicion() {
        if (!MEDIR_SENTENCIAS) {
            throw new IllegalStateException("La medición de sentencias se pide con -D" + MEDICION + "=true");
        }
    }

    /**
     * Cada clase de prueba con su propio {@code @DynamicPropertySource} levanta un contexto de Spring con su pool de
     * conexiones, y todos comparten este contenedor: las 100 conexiones por omisión de PostgreSQL no alcanzan.
     */
    private static final String MAXIMO_DE_CONEXIONES = "max_connections=400";

    private static PostgreSQLContainer arrancar() {
        List<String> orden = new ArrayList<>(List.of("postgres", "-c", "fsync=off", "-c", MAXIMO_DE_CONEXIONES));
        if (MEDIR_SENTENCIAS) {
            orden.addAll(List.of("-c", "shared_preload_libraries=pg_stat_statements"));
        }
        PostgreSQLContainer contenedor =
                new PostgreSQLContainer(IMAGEN).withDatabaseName(BASE).withCommand(orden.toArray(String[]::new));
        contenedor.start();
        crearRolesYEsquema(contenedor);
        return contenedor;
    }

    // Órdenes de preparación con valores generados aquí, nunca datos de entrada: CREATE ROLE no admite parámetros.
    private static void crearRolesYEsquema(PostgreSQLContainer contenedor) {
        try (Connection conexion = DriverManager.getConnection(
                        contenedor.getJdbcUrl(), contenedor.getUsername(), contenedor.getPassword());
                Statement orden = conexion.createStatement()) {
            orden.execute("CREATE ROLE " + ROL_DUENO + " LOGIN PASSWORD '" + CLAVE_DUENO + "'");
            orden.execute("CREATE ROLE " + ROL_APLICACION + " LOGIN PASSWORD '" + CLAVE_APLICACION + "'");
            orden.execute("CREATE ROLE " + ROL_LECTURA + " LOGIN PASSWORD '" + CLAVE_LECTURA + "'");
            orden.execute("REVOKE ALL ON DATABASE " + BASE + " FROM PUBLIC");
            orden.execute("GRANT CONNECT, TEMPORARY ON DATABASE " + BASE + " TO " + ROL_DUENO + ", " + ROL_APLICACION
                    + ", " + ROL_LECTURA);
            orden.execute("CREATE SCHEMA conciliacion AUTHORIZATION " + ROL_DUENO);
            if (MEDIR_SENTENCIAS) {
                orden.execute("CREATE EXTENSION pg_stat_statements");
            }
        } catch (SQLException e) {
            throw new IllegalStateException("No se pudo preparar la base de datos de prueba", e);
        }
    }
}
