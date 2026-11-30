package com.veris.conciliacion.batch.jobs;

import com.veris.conciliacion.batch.configuracion.PropiedadesRecepcion;
import com.veris.conciliacion.batch.corrida.LanzadorNormalizacion;
import com.veris.conciliacion.core.puertos.Reloj;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.step.StepExecution;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.FixedDelayTask;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;

/**
 * Programa la recepción con el programador de Spring (DEC-024), cada {@code CONCILIACION_RECEPCION_INTERVALO} contado
 * desde que termina la anterior, de modo que dos revisiones nunca se solapan. Sin carpeta configurada no programa
 * nada.
 */
@Configuration
@EnableScheduling
public class ProgramacionRecepcion implements SchedulingConfigurer {

    private static final Logger LOG = LoggerFactory.getLogger(ProgramacionRecepcion.class);

    private final PropiedadesRecepcion propiedades;
    private final JobOperator operador;
    private final Job recepcion;
    private final Reloj reloj;
    private final LanzadorNormalizacion normalizacion;

    public ProgramacionRecepcion(
            PropiedadesRecepcion propiedades,
            JobOperator operador,
            @Qualifier(RecepcionSftpJob.NOMBRE) Job recepcion,
            Reloj reloj,
            LanzadorNormalizacion normalizacion) {
        this.propiedades = propiedades;
        this.operador = operador;
        this.recepcion = recepcion;
        this.reloj = reloj;
        this.normalizacion = normalizacion;
    }

    @Override
    public void configureTasks(ScheduledTaskRegistrar registro) {
        if (propiedades.activa()) {
            // La primera revisión, también tras un intervalo: deja terminar el arranque y el despliegue de los packs
            registro.addFixedDelayTask(
                    new FixedDelayTask(this::lanzar, propiedades.intervalo(), propiedades.intervalo()));
            LOG.info("Recepción automática cada {}", propiedades.intervalo());
        } else {
            LOG.info("Recepción automática desactivada: no hay CONCILIACION_RECEPCION_CARPETA");
        }
    }

    /**
     * La normalización de lo validado en la revisión (AP-189). Va después de la revisión, no dentro: un job no se lanza
     * desde el paso de otro.
     */
    private void normalizarValidados(JobExecution ejecucion) {
        for (StepExecution paso : ejecucion.getStepExecutions()) {
            String validados = paso.getExecutionContext().getString(RecepcionSftpJob.VALIDADOS, "");
            for (String id : validados.split(",")) {
                if (!id.isBlank()) {
                    normalizacion.lanzar(Long.parseLong(id));
                }
            }
        }
    }

    /** Una ejecución del job; cada una es una instancia nueva, identificada por su momento. */
    public JobExecution lanzar() {
        JobParameters parametros = new JobParametersBuilder()
                .addString("momento", reloj.ahora().toString())
                .toJobParameters();
        try {
            JobExecution ejecucion = operador.start(recepcion, parametros);
            if (ejecucion.getStatus() != BatchStatus.COMPLETED) {
                LOG.error("ALERTA: la recepción automática terminó {} (CA-001-05)", ejecucion.getStatus());
                return ejecucion;
            }
            normalizarValidados(ejecucion);
            return ejecucion;
        } catch (Exception e) {
            throw new IllegalStateException("No se pudo lanzar la recepción automática", e);
        }
    }
}
