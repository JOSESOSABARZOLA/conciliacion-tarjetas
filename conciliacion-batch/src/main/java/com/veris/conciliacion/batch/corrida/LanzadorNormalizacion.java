package com.veris.conciliacion.batch.corrida;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobInstanceAlreadyCompleteException;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

/**
 * Lanza la normalización de un archivo validado (AP-189). Hay una instancia del job por archivo: una vez completada no
 * se repite, y una que falló se puede volver a lanzar desde donde quedó.
 */
@Component
public class LanzadorNormalizacion {

    private static final Logger LOG = LoggerFactory.getLogger(LanzadorNormalizacion.class);

    private final JobOperator operador;
    private final Job normalizacion;

    public LanzadorNormalizacion(JobOperator operador, @Qualifier(NormalizacionJob.NOMBRE) Job normalizacion) {
        this.operador = operador;
        this.normalizacion = normalizacion;
    }

    /** @return el estado en que terminó; {@code COMPLETED} también si ya estaba normalizado */
    public BatchStatus lanzar(long archivoId) {
        try {
            JobExecution ejecucion = operador.start(
                    normalizacion,
                    new JobParametersBuilder()
                            .addLong(NormalizacionJob.PARAMETRO_ARCHIVO, archivoId)
                            .toJobParameters());
            if (ejecucion.getStatus() != BatchStatus.COMPLETED) {
                LOG.error("ALERTA: la normalización del archivo {} terminó {}", archivoId, ejecucion.getStatus());
            }
            return ejecucion.getStatus();
        } catch (JobInstanceAlreadyCompleteException e) {
            return BatchStatus.COMPLETED;
        } catch (Exception e) {
            LOG.error("ALERTA: no se pudo lanzar la normalización del archivo {}", archivoId, e);
            return BatchStatus.FAILED;
        }
    }
}
