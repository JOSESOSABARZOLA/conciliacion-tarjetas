package com.veris.conciliacion.batch.corrida;

import com.veris.conciliacion.batch.aplicacion.corrida.ClavesDelRegistro;
import com.veris.conciliacion.batch.aplicacion.corrida.ColaDeCorridas;
import com.veris.conciliacion.batch.configuracion.PropiedadesCorrida;
import jakarta.annotation.PreDestroy;
import java.util.Optional;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;

/**
 * Los hilos de las corridas: corren a la vez como mucho {@code conciliacion.corrida.simultaneas} (OPT-14) y las demás
 * esperan su turno en orden de llegada. La cola vive en memoria, porque hay una sola instancia (DEC-024).
 *
 * <p>Dice el turno de una corrida que espera, para que quien la lanzó lo vea en su progreso (AP-391). No depende de
 * nada más que de su configuración, para que la consulta del progreso pueda leerlo sin depender del lanzador.
 */
@Component
public class EjecutorDeCorridas implements ColaDeCorridas {

    private static final Logger LOG = LoggerFactory.getLogger(EjecutorDeCorridas.class);

    private final ThreadPoolExecutor ejecutor;

    public EjecutorDeCorridas(PropiedadesCorrida propiedades) {
        int simultaneas = propiedades.simultaneas();
        AtomicInteger hilos = new AtomicInteger();
        this.ejecutor = new ThreadPoolExecutor(
                simultaneas,
                simultaneas,
                1,
                TimeUnit.MINUTES,
                new LinkedBlockingQueue<>(),
                tarea -> new Thread(tarea, "corrida-" + hilos.incrementAndGet()));
        // Sin corridas, no quedan hilos esperando
        this.ejecutor.allowCoreThreadTimeOut(true);
    }

    /** Ejecuta la corrida en cuanto haya un hilo libre; si no lo hay, la deja en la cola. */
    void ejecutar(long corridaId, Runnable trabajo) {
        int corriendo = ejecutor.getActiveCount();
        if (corriendo >= ejecutor.getMaximumPoolSize()) {
            LOG.info(
                    "La corrida {} espera su turno: corren {} y esperan {} antes que ella",
                    corridaId,
                    corriendo,
                    ejecutor.getQueue().size());
        }
        ejecutor.execute(new TareaDeCorrida(corridaId, trabajo));
    }

    /**
     * Una corrida está en cola si su tarea espera y no hay ningún hilo libre que la vaya a tomar: un hilo que acaba de
     * quedar libre la toma enseguida, aunque un instante figure en la cola.
     */
    @Override
    public Optional<Turno> turno(long corridaId) {
        int corriendo = ejecutor.getActiveCount();
        if (corriendo < ejecutor.getMaximumPoolSize()) {
            return Optional.empty();
        }
        int posicion = 0;
        for (Runnable tarea : ejecutor.getQueue()) {
            posicion++;
            if (tarea instanceof TareaDeCorrida espera && espera.corridaId() == corridaId) {
                return Optional.of(new Turno(posicion, corriendo));
            }
        }
        return Optional.empty();
    }

    /** Al cerrar, no se aceptan corridas nuevas; las que corren siguen hasta que la aplicación termina. */
    @PreDestroy
    void cerrar() {
        ejecutor.shutdown();
    }

    /**
     * La tarea de una corrida, con su id, para saber en qué lugar de la cola espera (AP-391). Mientras corre, el id va
     * en cada línea del registro técnico del hilo, y se retira al terminar: el hilo sirve después a otra corrida
     * (RNF-060; {@code LOGGING_AND_OBSERVABILITY.md §3.2}).
     */
    record TareaDeCorrida(long corridaId, Runnable trabajo) implements Runnable {

        @Override
        public void run() {
            MDC.put(ClavesDelRegistro.CORRIDA, Long.toString(corridaId));
            try {
                trabajo.run();
            } finally {
                MDC.remove(ClavesDelRegistro.CORRIDA);
                MDC.remove(ClavesDelRegistro.PASO);
            }
        }
    }
}
