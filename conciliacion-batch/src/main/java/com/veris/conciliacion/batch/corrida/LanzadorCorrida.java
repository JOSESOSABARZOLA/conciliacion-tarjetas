package com.veris.conciliacion.batch.corrida;

import com.veris.conciliacion.batch.aplicacion.corrida.CorridaLanzada;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaService;
import com.veris.conciliacion.batch.configuracion.PropiedadesCorrida;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Lanza el job de una corrida cuando su creación se confirma en la base, en otro hilo: quien la lanza no espera a que
 * termine (BACKEND_COMPONENT_DESIGN §7.2). Si el job no se puede lanzar, la corrida falla y se alerta: nunca queda una
 * corrida en ejecución sin job.
 *
 * <p>Corren a la vez como mucho {@code conciliacion.corrida.simultaneas} corridas (OPT-14): las demás esperan su turno
 * en orden de llegada, ya {@code EN_EJECUCION}. La cola vive en memoria, porque hay una sola instancia (DEC-024): si la
 * aplicación se reinicia, {@link RecuperacionDeCorridas} pasa a {@code FALLIDA} las que esperaban.
 *
 * <p>El job corre en el mismo hilo: cuando termina, si no terminó bien, se registra su fallo aunque la base tarde en
 * volver (HV-08). Si el job ya lo registró, no cambia nada.
 */
@Component
public class LanzadorCorrida {

    private static final Logger LOG = LoggerFactory.getLogger(LanzadorCorrida.class);

    /** Cada cuánto se reintenta registrar el fallo mientras la base no responde, y hasta cuándo (HV-08). */
    static final Duration REINTENTO = Duration.ofSeconds(15);

    static final Duration MAXIMO_DE_REINTENTOS = Duration.ofHours(1);

    /** Sin la base, no se sabe si el job llegó a correr: no se dice que no se lanzó (HV-07). */
    static final String CORRIDA_DETENIDA = "La corrida se detuvo: ";

    private final JobOperator operador;
    private final Job preparacion;
    private final Job conciliacion;
    private final Job reproceso;
    private final CorridaService corridas;
    private final ThreadPoolExecutor ejecutor;
    private final RegistroDelFallo registro = new RegistroDelFallo(REINTENTO, MAXIMO_DE_REINTENTOS);

    public LanzadorCorrida(
            JobOperator operador,
            @Qualifier(PreparacionJob.NOMBRE) Job preparacion,
            @Qualifier(ConciliacionJob.NOMBRE) Job conciliacion,
            @Qualifier(ReprocesoJob.NOMBRE) Job reproceso,
            CorridaService corridas,
            PropiedadesCorrida propiedades) {
        this.operador = operador;
        this.preparacion = preparacion;
        this.conciliacion = conciliacion;
        this.reproceso = reproceso;
        this.corridas = corridas;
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

    /** Al cerrar, no se aceptan corridas nuevas; las que corren siguen hasta que la aplicación termina. */
    @PreDestroy
    void cerrar() {
        ejecutor.shutdown();
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void alConfirmarse(CorridaLanzada lanzada) {
        Job job = switch (lanzada.tipo()) {
            case PREPARACION -> preparacion;
            case CONCILIACION -> conciliacion;
            case REPROCESO_ERRORES -> reproceso;
        };
        int corriendo = ejecutor.getActiveCount();
        if (corriendo >= ejecutor.getMaximumPoolSize()) {
            LOG.info(
                    "La corrida {} espera su turno: corren {} y esperan {} antes que ella",
                    lanzada.corridaId(),
                    corriendo,
                    ejecutor.getQueue().size());
        }
        ejecutor.execute(() -> ejecutar(job, lanzada.corridaId()));
    }

    private void ejecutar(Job job, long corridaId) {
        String motivo;
        try {
            JobExecution ejecucion = operador.start(
                    job,
                    new JobParametersBuilder()
                            .addLong(ConciliacionJob.PARAMETRO_CORRIDA, corridaId)
                            .toJobParameters());
            if (ejecucion.getStatus() == BatchStatus.COMPLETED) {
                return;
            }
            motivo = FalloDeLaCorrida.motivo(ejecucion);
        } catch (Exception e) {
            // Sin la base, el job puede fallar al guardar su estado después de correr, sin pasar por FalloDeLaCorrida
            LOG.error("ALERTA: el job de la corrida {} no se pudo lanzar o no terminó", corridaId, e);
            motivo = motivoSinJob(e);
        }
        String registrado = motivo;
        registro.registrar(corridaId, () -> corridas.fallar(corridaId, registrado));
    }

    static String motivoSinJob(Exception error) {
        if (FalloDeLaCorrida.perdidaDeConexion(error)) {
            return CORRIDA_DETENIDA + FalloDeLaCorrida.CONEXION_PERDIDA + FalloDeLaCorrida.RELANZAR;
        }
        return "No se pudo lanzar el job: " + FalloDeLaCorrida.motivo(error);
    }
}
