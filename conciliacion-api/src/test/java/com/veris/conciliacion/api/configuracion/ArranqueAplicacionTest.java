package com.veris.conciliacion.api.configuracion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.veris.conciliacion.api.AplicacionConciliacion;
import com.veris.conciliacion.api.integracion.BaseDeDatosDePrueba;
import com.veris.conciliacion.api.integracion.ConfiguracionDePrueba;
import com.veris.conciliacion.batch.configuracion.PropiedadesAlmacen;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.StandardEnvironment;

/**
 * Arranca la aplicación real, como lo hace {@code main}, para comprobar que no arranca sin un perfil
 * válido (P-01) ni sin sus propiedades obligatorias (SEC-072).
 */
@DisplayName("Arranque de la aplicación: perfil y propiedades obligatorias")
class ArranqueAplicacionTest {

    private static final String RUTA_DE_PRUEBA = "target/almacen-prueba";
    private static final String CON_RUTA = "--conciliacion.almacen.ruta=" + RUTA_DE_PRUEBA;
    private static final String PERFIL_LOCAL = "--spring.profiles.active=local";
    private static final String CON_PACKS_RUTA = "--" + ConfiguracionDePrueba.PACKS_RUTA;
    private static final String CON_PACKS_COMMIT = "--" + ConfiguracionDePrueba.PACKS_COMMIT;
    private static final String[] CON_ENTRADA = {
        "--" + ConfiguracionDePrueba.ENTRADA_TAMANO,
        "--" + ConfiguracionDePrueba.ENTRADA_FILAS,
        "--" + ConfiguracionDePrueba.ENTRADA_MIEMBROS,
        "--" + ConfiguracionDePrueba.ENTRADA_DESCOMPRIMIDO,
        "--" + ConfiguracionDePrueba.ENTRADA_RELACION,
        "--" + ConfiguracionDePrueba.CORRIDA_BLOQUE
    };

    @Test
    @DisplayName("P-01 Con el perfil local y la ruta del almacén, la aplicación arranca")
    void arrancaConPerfilYRuta() {
        try (ConfigurableApplicationContext contexto = arrancar(PERFIL_LOCAL, CON_RUTA)) {
            assertThat(contexto.getBean(PropiedadesAlmacen.class).ruta()).isEqualTo(RUTA_DE_PRUEBA);
        }
    }

    @Test
    @DisplayName("P-01 Sin perfil, la aplicación no arranca")
    void noArrancaSinPerfil() {
        assertThatThrownBy(() -> arrancar(CON_RUTA)).hasStackTraceContaining("SPRING_PROFILES_ACTIVE");
    }

    @ParameterizedTest(name = "P-01 Con el perfil «{0}», la aplicación no arranca")
    @ValueSource(strings = {"dev", "local,prod"})
    void noArrancaConPerfilNoValido(String perfil) {
        assertThatThrownBy(() -> arrancar("--spring.profiles.active=" + perfil, CON_RUTA))
                .hasStackTraceContaining("SPRING_PROFILES_ACTIVE");
    }

    @Test
    @DisplayName("CP-SEC072-1 Sin la ruta del almacén, la aplicación no arranca")
    void noArrancaSinRuta() {
        assertThatThrownBy(() -> arrancar(PERFIL_LOCAL))
                .hasStackTraceContaining("conciliacion.almacen")
                .hasStackTraceContaining("ruta");
    }

    @Test
    @DisplayName("CP-SEC072-2 Con la ruta del almacén vacía, la aplicación no arranca")
    void noArrancaConRutaVacia() {
        assertThatThrownBy(() -> arrancar(PERFIL_LOCAL, "--conciliacion.almacen.ruta="))
                .hasStackTraceContaining("conciliacion.almacen")
                .hasStackTraceContaining("ruta");
    }

    @Test
    @DisplayName("CP-SEC072-4 Sin la ruta de los packs, la aplicación no arranca")
    void noArrancaSinRutaDePacks() {
        assertThatThrownBy(() -> arrancarSinPacks(PERFIL_LOCAL, CON_RUTA, CON_PACKS_COMMIT))
                .hasStackTraceContaining("conciliacion.packs")
                .hasStackTraceContaining("CONCILIACION_PACKS_RUTA");
    }

    @Test
    @DisplayName("CP-SEC072-5 Sin el commit de los packs, la aplicación no arranca")
    void noArrancaSinCommitDePacks() {
        assertThatThrownBy(() -> arrancarSinPacks(PERFIL_LOCAL, CON_RUTA, CON_PACKS_RUTA))
                .hasStackTraceContaining("conciliacion.packs")
                .hasStackTraceContaining("CONCILIACION_PACKS_COMMIT");
    }

    @Test
    @DisplayName("CP-SEC072-3 Sin la dirección de la base de datos, la aplicación no arranca")
    void noArrancaSinBaseDeDatos() {
        // Spring no puede crear la conexión: sin dirección no sabe qué controlador usar.
        String[] sinBaseDeDatos = Stream.concat(
                        Stream.of(PERFIL_LOCAL, CON_RUTA, CON_PACKS_RUTA, CON_PACKS_COMMIT), Stream.of(CON_ENTRADA))
                .toArray(String[]::new);
        assertThatThrownBy(() -> arrancarSinBaseDeDatos(sinBaseDeDatos))
                .hasStackTraceContaining("dataSource")
                .hasStackTraceContaining("suitable driver class");
    }

    @Test
    @DisplayName("CP-SEC072-6 Sin los límites de los archivos de entrada, la aplicación no arranca")
    void noArrancaSinLimitesDeEntrada() {
        String[] sinLimites = Stream.concat(
                        Stream.of(BaseDeDatosDePrueba.comoArgumentos()),
                        Stream.of(PERFIL_LOCAL, CON_RUTA, CON_PACKS_RUTA, CON_PACKS_COMMIT))
                .toArray(String[]::new);

        assertThatThrownBy(() -> arrancarSinBaseDeDatos(sinLimites))
                .hasStackTraceContaining("CONCILIACION_ENTRADA_TAMANO")
                .hasStackTraceContaining("CONCILIACION_ENTRADA_ZIP_*");
    }

    @Test
    @DisplayName("CP-SEC072-9 Sin el tamaño del bloque de la corrida, la aplicación no arranca (AP-191)")
    void noArrancaSinBloqueDeLaCorrida() {
        String[] sinBloque = Stream.of(
                        Stream.of(BaseDeDatosDePrueba.comoArgumentos()),
                        Stream.of(CON_ENTRADA).filter(argumento -> !argumento.contains("conciliacion.corrida.")),
                        Stream.of(PERFIL_LOCAL, CON_RUTA, CON_PACKS_RUTA, CON_PACKS_COMMIT))
                .flatMap(argumentos -> argumentos)
                .toArray(String[]::new);

        assertThatThrownBy(() -> arrancarSinBaseDeDatos(sinBloque))
                .hasStackTraceContaining("CONCILIACION_CORRIDA_BLOQUE");
    }

    @Test
    @DisplayName("CP-019-04-5 La conexión con la base espera 300 s como mucho, o lo que diga"
            + " CONCILIACION_BASE_ESPERA_MAXIMA (HV-08; AP-343)")
    void esperaMaximaDeLaBase() throws SQLException {
        try (ConfigurableApplicationContext contexto = arrancar(PERFIL_LOCAL, CON_RUTA);
                Connection conexion = contexto.getBean(DataSource.class).getConnection()) {
            assertThat(conexion.getNetworkTimeout()).isEqualTo(300_000);
        }
        try (ConfigurableApplicationContext contexto =
                        arrancar(PERFIL_LOCAL, CON_RUTA, "--conciliacion.base.espera-maxima=42");
                Connection conexion = contexto.getBean(DataSource.class).getConnection()) {
            assertThat(conexion.getNetworkTimeout()).isEqualTo(42_000);
        }
    }

    @Test
    @DisplayName("CP-SEC072-7 Con carpeta de recepción y sin intervalo, la aplicación no arranca")
    void noArrancaConCarpetaSinIntervalo() {
        assertThatThrownBy(() -> arrancar(PERFIL_LOCAL, CON_RUTA, "--conciliacion.recepcion.carpeta=target"))
                .hasStackTraceContaining("CONCILIACION_RECEPCION_INTERVALO");
    }

    /** Arranca con la base de datos de prueba y los packs del repositorio. */
    private static ConfigurableApplicationContext arrancar(String... argumentos) {
        return arrancarSinPacks(Stream.concat(Stream.of(CON_PACKS_RUTA, CON_PACKS_COMMIT), Stream.of(argumentos))
                .toArray(String[]::new));
    }

    /** Arranca con la base de datos de prueba y los límites de entrada; los packs, solo si vienen en los argumentos. */
    private static ConfigurableApplicationContext arrancarSinPacks(String... argumentos) {
        return arrancarSinBaseDeDatos(Stream.of(
                        Stream.of(BaseDeDatosDePrueba.comoArgumentos()), Stream.of(CON_ENTRADA), Stream.of(argumentos))
                .flatMap(s -> s)
                .toArray(String[]::new));
    }

    /**
     * Arranca sin servidor web y sin las variables de entorno ni las propiedades de sistema de la máquina,
     * para que el resultado no dependa de un {@code .env} cargado en la terminal.
     */
    private static ConfigurableApplicationContext arrancarSinBaseDeDatos(String... argumentos) {
        StandardEnvironment entorno = new StandardEnvironment();
        entorno.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        entorno.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        SpringApplication aplicacion = AplicacionConciliacion.crear();
        aplicacion.setEnvironment(entorno);
        String[] todos = Stream.concat(Stream.of("--spring.main.web-application-type=none"), Stream.of(argumentos))
                .toArray(String[]::new);
        return aplicacion.run(todos);
    }
}
