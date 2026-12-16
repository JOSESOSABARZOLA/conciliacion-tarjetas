package com.veris.conciliacion.api.integracion.corrida;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.veris.conciliacion.api.integracion.BaseDeDatosDePrueba;
import com.veris.conciliacion.api.integracion.ConfiguracionDePrueba;
import com.veris.conciliacion.api.integracion.ingesta.ArchivosSinteticos;
import com.veris.conciliacion.api.sinteticos.VolumenSintetico;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaService;
import com.veris.conciliacion.batch.aplicacion.corrida.Etapa;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaService;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import com.veris.conciliacion.batch.persistencia.compartido.ParticionesMensuales;
import com.veris.conciliacion.core.puertos.Reloj;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Corridas de cortes distintos lanzadas a la vez (HV-11, HV-12; AP-358), sobre PostgreSQL 18.7 real. Antes del arreglo,
 * con dos o más a la vez, unas fallaban al crear su job ({@code SERIALIZABLE}) y otras por un interbloqueo al crear la
 * partición del mes dentro de la transacción que ya había escrito. Datos sintéticos.
 */
@Tag("integracion")
@SpringBootTest(
        properties = {
            ConfiguracionDePrueba.ALMACEN,
            ConfiguracionDePrueba.PACKS_RUTA,
            ConfiguracionDePrueba.PACKS_COMMIT,
            ConfiguracionDePrueba.ENTRADA_TAMANO,
            ConfiguracionDePrueba.ENTRADA_FILAS,
            ConfiguracionDePrueba.ENTRADA_MIEMBROS,
            ConfiguracionDePrueba.ENTRADA_DESCOMPRIMIDO,
            ConfiguracionDePrueba.ENTRADA_RELACION,
            ConfiguracionDePrueba.CORRIDA_BLOQUE
        })
@DisplayName("Corridas de cortes distintos a la vez (HV-11, HV-12)")
class CorridasSimultaneasTest {

    /** Siete martes de meses que ninguna otra prueba usa: ninguno tiene todavía su partición. */
    private static final List<LocalDate> CORTES = IntStream.range(0, 7)
            .mapToObj(semana -> LocalDate.of(2031, 3, 4).plusWeeks(semana))
            .toList();

    /** El mínimo del generador: bloques de 1.000 vales entre 3 archivos. */
    private static final int VALES = 3_000;

    private static final DateTimeFormatter MES = DateTimeFormatter.ofPattern("yyyyMM");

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
    private JdbcTemplate jdbc;

    @Autowired
    private ParticionesMensuales particiones;

    @Autowired
    private PlatformTransactionManager transacciones;

    @Autowired
    private Reloj reloj;

    @Test
    @DisplayName(
            "CP-019-04-6 Siete preparaciones de cortes distintos, lanzadas a la vez en meses sin partición, terminan"
                    + " todas")
    void sietePreparacionesALaVez() throws Exception {
        EscenarioDeConciliacion escenarios = new EscenarioDeConciliacion(ingesta, corridas, usuarios, jdbc);
        assertThat(particionesDe(CORTES)).as("las particiones no existen antes").isEmpty();
        VolumenSintetico.Varias varias = VolumenSintetico.generarVarias(
                Path.of(ConfiguracionDePrueba.RUTA_PACKS), CORTES, ArchivosSinteticos.nuevaSemilla(), VALES, 2_000, 10);
        List<Long> cortes = new ArrayList<>();
        for (byte[] zip : varias.entregas()) {
            cortes.add(escenarios.corteDe(escenarios.recibirEntrega(zip)));
        }

        List<Long> lanzadas = aLaVez(cortes);
        lanzadas.forEach(escenarios::esperar);

        assertThat(lanzadas).hasSize(CORTES.size());
        assertThat(lanzadas)
                .as("cada preparación terminó")
                .allSatisfy(corrida -> assertThat(escenarios.estado(corrida)).isEqualTo("COMPLETADA"));
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM transacciones_canonicas WHERE corte_id = ANY(?)", Integer.class, (Object)
                                cortes.toArray(Long[]::new)))
                .as("los vales de todos los cortes, una sola vez")
                .isEqualTo(CORTES.size() * VALES);
        assertThat(particionesDe(CORTES))
                .as("las particiones de los meses de los vales")
                .isNotEmpty();
    }

    @Test
    @DisplayName("CP-019-04-7 Al arrancar existen las particiones del mes en curso y del siguiente")
    void particionesPorAdelantado() {
        LocalDate mes = reloj.hoy().withDayOfMonth(1);
        for (String tabla : List.of("transacciones_canonicas", "partidas_estado_cuenta")) {
            for (LocalDate cual : List.of(mes, mes.plusMonths(1))) {
                assertThat(jdbc.queryForObject(
                                "SELECT to_regclass(?) IS NOT NULL",
                                Boolean.class,
                                "conciliacion." + tabla + "_" + cual.format(MES)))
                        .as(tabla + " " + cual)
                        .isTrue();
            }
        }
    }

    @Test
    @DisplayName("CP-019-04-7 Una partición no se crea con una transacción abierta")
    void noDentroDeUnaTransaccion() {
        assertThatThrownBy(() -> new TransactionTemplate(transacciones)
                        .executeWithoutResult(estado -> particiones.asegurar(
                                ParticionesMensuales.Tabla.TRANSACCIONES_CANONICAS, List.of(LocalDate.of(2031, 9, 1)))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("antes de abrir la transacción");
        assertThat(jdbc.queryForObject(
                        "SELECT to_regclass('conciliacion.transacciones_canonicas_203109') IS NOT NULL", Boolean.class))
                .isFalse();
    }

    @Test
    @DisplayName("CP-019-04-9 Una partición espera su turno: se crea cuando termina el registro en curso")
    void laParticionEsperaSuTurno() throws Exception {
        String particion = "conciliacion.transacciones_canonicas_203110";
        CountDownLatch conTurno = new CountDownLatch(1);
        CountDownLatch terminar = new CountDownLatch(1);
        try (ExecutorService hilos = Executors.newFixedThreadPool(2)) {
            Future<?> registro =
                    hilos.submit(() -> new TransactionTemplate(transacciones).executeWithoutResult(estado -> {
                        particiones.turnoParaEscribir();
                        conTurno.countDown();
                        try {
                            terminar.await(60, TimeUnit.SECONDS);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                    }));
            assertThat(conTurno.await(30, TimeUnit.SECONDS)).isTrue();
            Future<?> creacion = hilos.submit(() -> particiones.asegurar(
                    ParticionesMensuales.Tabla.TRANSACCIONES_CANONICAS, List.of(LocalDate.of(2031, 10, 15))));
            Thread.sleep(1_500);
            assertThat(creacion.isDone()).as("espera a que termine el registro").isFalse();
            assertThat(jdbc.queryForObject("SELECT to_regclass(?) IS NOT NULL", Boolean.class, particion))
                    .isFalse();
            terminar.countDown();
            registro.get(30, TimeUnit.SECONDS);
            creacion.get(30, TimeUnit.SECONDS);
        }
        assertThat(jdbc.queryForObject("SELECT to_regclass(?) IS NOT NULL", Boolean.class, particion))
                .isTrue();
    }

    @Test
    @DisplayName("CP-019-04-9 El turno de escritura se pide dentro de la transacción que registra")
    void elTurnoVaDentroDeLaTransaccion() {
        assertThatThrownBy(() -> particiones.turnoParaEscribir())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("dentro de la transacción");
    }

    /** Lanza la preparación de cada corte desde su propio hilo, todos a la vez. */
    private List<Long> aLaVez(List<Long> cortes) throws Exception {
        CyclicBarrier salida = new CyclicBarrier(cortes.size());
        long sistema = usuarios.idDelSistema();
        try (ExecutorService hilos = Executors.newFixedThreadPool(cortes.size())) {
            List<CompletableFuture<Long>> lanzamientos = cortes.stream()
                    .map(corte -> CompletableFuture.supplyAsync(
                            () -> {
                                try {
                                    salida.await();
                                } catch (Exception e) {
                                    throw new IllegalStateException(e);
                                }
                                return corridas.lanzar(EscenarioDeConciliacion.DINERS, corte, Etapa.PREPARAR, sistema)
                                        .corridaId();
                            },
                            hilos))
                    .toList();
            List<Long> ids = new ArrayList<>();
            for (CompletableFuture<Long> lanzamiento : lanzamientos) {
                ids.add(lanzamiento.get());
            }
            return ids;
        }
    }

    /** Las particiones de vales que existen para los meses de unos cortes y de la semana anterior. */
    private List<String> particionesDe(List<LocalDate> cortes) {
        List<String> nombres = cortes.stream()
                .flatMap(corte -> java.util.stream.Stream.of(corte, corte.minusDays(7)))
                .map(fecha -> "conciliacion.transacciones_canonicas_" + fecha.format(MES))
                .distinct()
                .toList();
        return nombres.stream()
                .filter(nombre -> Boolean.TRUE.equals(
                        jdbc.queryForObject("SELECT to_regclass(?) IS NOT NULL", Boolean.class, nombre)))
                .toList();
    }
}
