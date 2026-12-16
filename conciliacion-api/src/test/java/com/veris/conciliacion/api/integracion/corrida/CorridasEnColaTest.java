package com.veris.conciliacion.api.integracion.corrida;

import static org.assertj.core.api.Assertions.assertThat;

import com.veris.conciliacion.api.integracion.BaseDeDatosDePrueba;
import com.veris.conciliacion.api.integracion.ConfiguracionDePrueba;
import com.veris.conciliacion.api.integracion.ingesta.ArchivosSinteticos;
import com.veris.conciliacion.api.sinteticos.VolumenSintetico;
import com.veris.conciliacion.batch.aplicacion.corrida.ColaDeCorridas;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService.ProgresoDeCorrida;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaService;
import com.veris.conciliacion.batch.aplicacion.corrida.Etapa;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaService;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * La cola de corridas (OPT-14; AP-358): con {@code conciliacion.corrida.simultaneas} en 1, las corridas lanzadas a la
 * vez corren una detrás de otra y terminan todas. Datos sintéticos.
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
            ConfiguracionDePrueba.CORRIDA_BLOQUE,
            "conciliacion.corrida.simultaneas=1"
        })
@DisplayName("Cola de corridas (OPT-14)")
class CorridasEnColaTest {

    private static final List<LocalDate> CORTES = IntStream.range(0, 3)
            .mapToObj(semana -> LocalDate.of(2031, 6, 3).plusWeeks(semana))
            .toList();

    /** El mínimo del generador: bloques de 1.000 vales entre 3 archivos. */
    private static final int VALES = 3_000;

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
    private CorridaQueryService consultas;

    @Test
    @DisplayName("CP-019-04-11 La corrida que espera su turno lo dice en su progreso: en cola, su posición y cuántas"
            + " corren; al entrar, deja de estarlo (AP-391)")
    void laQueEsperaLoDice() {
        EscenarioDeConciliacion escenarios = new EscenarioDeConciliacion(ingesta, corridas, usuarios, jdbc);
        VolumenSintetico.Varias varias = VolumenSintetico.generarVarias(
                Path.of(ConfiguracionDePrueba.RUTA_PACKS),
                List.of(LocalDate.of(2031, 6, 24), LocalDate.of(2031, 7, 1)),
                ArchivosSinteticos.nuevaSemilla(),
                VALES,
                2_000,
                10);
        List<Long> cortes = new ArrayList<>();
        for (byte[] zip : varias.entregas()) {
            cortes.add(escenarios.corteDe(escenarios.recibirEntrega(zip)));
        }
        long sistema = usuarios.idDelSistema();
        long primera = corridas.lanzar(EscenarioDeConciliacion.DINERS, cortes.get(0), Etapa.PREPARAR, sistema)
                .corridaId();
        long segunda = corridas.lanzar(EscenarioDeConciliacion.DINERS, cortes.get(1), Etapa.PREPARAR, sistema)
                .corridaId();

        ProgresoDeCorrida esperando = consultas.progreso(segunda).orElseThrow();
        assertThat(esperando.estado()).isEqualTo("EN_EJECUCION");
        assertThat(esperando.enCola()).contains(new ColaDeCorridas.Turno(1, 1));
        assertThat(consultas.progreso(primera).orElseThrow().enCola())
                .as("la que corre")
                .isEmpty();

        escenarios.esperar(primera);
        escenarios.esperar(segunda);
        assertThat(consultas.progreso(segunda).orElseThrow().enCola())
                .as("ya corrió")
                .isEmpty();
        assertThat(escenarios.estado(segunda)).isEqualTo("COMPLETADA");
    }

    @Test
    @DisplayName(
            "CP-019-04-8 Con una corrida a la vez, tres lanzadas juntas corren una detrás de otra y terminan todas")
    void unaDetrasDeOtra() throws Exception {
        EscenarioDeConciliacion escenarios = new EscenarioDeConciliacion(ingesta, corridas, usuarios, jdbc);
        VolumenSintetico.Varias varias = VolumenSintetico.generarVarias(
                Path.of(ConfiguracionDePrueba.RUTA_PACKS), CORTES, ArchivosSinteticos.nuevaSemilla(), VALES, 2_000, 10);
        List<Long> cortes = new ArrayList<>();
        for (byte[] zip : varias.entregas()) {
            cortes.add(escenarios.corteDe(escenarios.recibirEntrega(zip)));
        }
        long sistema = usuarios.idDelSistema();
        CyclicBarrier salida = new CyclicBarrier(cortes.size());
        List<Long> lanzadas = new ArrayList<>();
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
            for (CompletableFuture<Long> lanzamiento : lanzamientos) {
                lanzadas.add(lanzamiento.get());
            }
        }
        lanzadas.forEach(escenarios::esperar);

        assertThat(lanzadas)
                .as("cada preparación terminó")
                .allSatisfy(corrida -> assertThat(escenarios.estado(corrida)).isEqualTo("COMPLETADA"));
        List<Map<String, Object>> jobs = jdbc.queryForList(
                "SELECT e.start_time AS inicio, e.end_time AS fin FROM corridas c"
                        + " JOIN batch_job_execution e ON e.job_instance_id = c.job_instance_id"
                        + " WHERE c.id = ANY(?) ORDER BY e.start_time",
                (Object) lanzadas.toArray(Long[]::new));
        assertThat(jobs).hasSize(CORTES.size());
        for (int i = 1; i < jobs.size(); i++) {
            assertThat(((java.sql.Timestamp) jobs.get(i).get("inicio")).toInstant())
                    .as("el job %d empieza cuando terminó el anterior", i + 1)
                    .isAfterOrEqualTo(((java.sql.Timestamp) jobs.get(i - 1).get("fin")).toInstant());
        }
    }
}
