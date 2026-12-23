package com.veris.conciliacion.batch.corrida;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.veris.conciliacion.batch.aplicacion.corrida.ClavesDelRegistro;
import com.veris.conciliacion.batch.aplicacion.corrida.ColaDeCorridas.Turno;
import com.veris.conciliacion.batch.configuracion.PropiedadesCorrida;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

/** El turno de las corridas que esperan porque ya corren todas las que se permiten a la vez (OPT-14; AP-391). */
@DisplayName("Ejecutor de corridas y su cola (AP-391)")
class EjecutorDeCorridasTest {

    private static final Duration ESPERA = Duration.ofSeconds(10);

    private final CountDownLatch soltar = new CountDownLatch(1);
    private final EjecutorDeCorridas ejecutor = new EjecutorDeCorridas(new PropiedadesCorrida(1_000, 2));

    @AfterEach
    void cerrar() {
        soltar.countDown();
        ejecutor.cerrar();
    }

    @Test
    @DisplayName("CP-019-04-10 Una corrida que espera sabe su lugar en la cola y cuántas corren; la que corre, no está"
            + " en cola")
    void turnoDeLasQueEsperan() throws InterruptedException {
        CountDownLatch empezadas = new CountDownLatch(2);
        for (long corrida = 1; corrida <= 4; corrida++) {
            ejecutor.ejecutar(corrida, () -> {
                empezadas.countDown();
                esperar(soltar);
            });
        }
        assertThat(empezadas.await(ESPERA.toSeconds(), TimeUnit.SECONDS)).isTrue();

        assertThat(ejecutor.turno(1)).isEmpty();
        assertThat(ejecutor.turno(2)).isEmpty();
        assertThat(ejecutor.turno(3)).contains(new Turno(1, 2));
        assertThat(ejecutor.turno(4)).contains(new Turno(2, 2));
        assertThat(ejecutor.turno(99)).as("una corrida que no se lanzó").isEmpty();

        soltar.countDown();
        hasta(() -> ejecutor.turno(3).isEmpty() && ejecutor.turno(4).isEmpty());
        assertThat(ejecutor.turno(3)).as("al terminar las primeras, entra").isEmpty();
    }

    @Test
    @DisplayName("CP-019-04-10 Con hilos libres, ninguna corrida está en cola")
    void sinCola() throws InterruptedException {
        CountDownLatch empezada = new CountDownLatch(1);
        ejecutor.ejecutar(1, () -> {
            empezada.countDown();
            esperar(soltar);
        });
        assertThat(empezada.await(ESPERA.toSeconds(), TimeUnit.SECONDS)).isTrue();

        assertThat(ejecutor.turno(1)).isEmpty();
    }

    @Test
    @DisplayName("CP-RNF060-3 La corrida va en el registro del hilo que la ejecuta, en otro hilo que quien la lanza")
    void corridaEnElRegistroDelHilo() throws InterruptedException {
        AtomicReference<String> vista = new AtomicReference<>();
        CountDownLatch terminada = new CountDownLatch(1);

        ejecutor.ejecutar(9, () -> {
            vista.set(MDC.get(ClavesDelRegistro.CORRIDA));
            terminada.countDown();
        });

        assertThat(terminada.await(ESPERA.toSeconds(), TimeUnit.SECONDS)).isTrue();
        assertThat(vista).hasValue("9");
        assertThat(MDC.get(ClavesDelRegistro.CORRIDA))
                .as("quien la lanza no la lleva")
                .isNull();
    }

    @Test
    @DisplayName("CP-RNF060-3 Al terminar la corrida, bien o con error, su id y su paso se retiran del hilo, que sirve"
            + " después a otra")
    void corridaRetiradaAlTerminar() {
        AtomicReference<String> vista = new AtomicReference<>();

        new EjecutorDeCorridas.TareaDeCorrida(7, () -> {
                    vista.set(MDC.get(ClavesDelRegistro.CORRIDA));
                    MDC.put(ClavesDelRegistro.PASO, "CRUZAR");
                })
                .run();

        assertThat(vista).hasValue("7");
        assertThat(MDC.get(ClavesDelRegistro.CORRIDA)).isNull();
        assertThat(MDC.get(ClavesDelRegistro.PASO)).isNull();

        assertThatThrownBy(() -> new EjecutorDeCorridas.TareaDeCorrida(8, () -> {
                            MDC.put(ClavesDelRegistro.PASO, "CONTROLAR");
                            throw new IllegalStateException("falla sintética");
                        })
                        .run())
                .isInstanceOf(IllegalStateException.class);
        assertThat(MDC.get(ClavesDelRegistro.CORRIDA)).isNull();
        assertThat(MDC.get(ClavesDelRegistro.PASO)).isNull();
    }

    private static void esperar(CountDownLatch cerrojo) {
        try {
            cerrojo.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void hasta(BooleanSupplier condicion) throws InterruptedException {
        Instant limite = Instant.now().plus(ESPERA);
        while (!condicion.getAsBoolean() && Instant.now().isBefore(limite)) {
            TimeUnit.MILLISECONDS.sleep(20);
        }
    }
}
