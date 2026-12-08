package com.veris.conciliacion.batch.corrida;

import com.veris.conciliacion.batch.aplicacion.corrida.CorridaLanzada;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.SimpleAsyncTaskExecutor;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Lanza el job de una corrida cuando su creación se confirma en la base, en otro hilo: quien la lanza no espera a que
 * termine (BACKEND_COMPONENT_DESIGN §7.2). Si el job no se puede lanzar, la corrida falla y se alerta: nunca queda una
 * corrida en ejecución sin job.
 */
@Component
public class LanzadorCorrida {

    private static final Logger LOG = LoggerFactory.getLogger(LanzadorCorrida.class);

    private final JobOperator operador;
    private final Job preparacion;
    private final Job conciliacion;
    private final Job reproceso;
    private final CorridaService corridas;
    private final TaskExecutor ejecutor = new SimpleAsyncTaskExecutor("corrida-");

    public LanzadorCorrida(
            JobOperator operador,
            @Qualifier(PreparacionJob.NOMBRE) Job preparacion,
            @Qualifier(ConciliacionJob.NOMBRE) Job conciliacion,
            @Qualifier(ReprocesoJob.NOMBRE) Job reproceso,
            CorridaService corridas) {
        this.operador = operador;
        this.preparacion = preparacion;
        this.conciliacion = conciliacion;
        this.reproceso = reproceso;
        this.corridas = corridas;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void alConfirmarse(CorridaLanzada lanzada) {
        Job job = switch (lanzada.tipo()) {
            case PREPARACION -> preparacion;
            case CONCILIACION -> conciliacion;
            case REPROCESO_ERRORES -> reproceso;
        };
        ejecutor.execute(() -> ejecutar(job, lanzada.corridaId()));
    }

    private void ejecutar(Job job, long corridaId) {
        try {
            operador.start(
                    job,
                    new JobParametersBuilder()
                            .addLong(ConciliacionJob.PARAMETRO_CORRIDA, corridaId)
                            .toJobParameters());
        } catch (Exception e) {
            LOG.error("ALERTA: no se pudo lanzar el job de la corrida {}", corridaId, e);
            corridas.fallar(corridaId, "No se pudo lanzar el job: " + FalloDeLaCorrida.motivo(e));
        }
    }
}
