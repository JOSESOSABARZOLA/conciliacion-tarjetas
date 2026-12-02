package com.veris.conciliacion.batch.corrida;

import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * El job del reproceso de los errores abiertos de un corte (RF-044; FLN-07), con el identificador de la corrida como
 * parámetro. Sus pasos llevan los mismos códigos de avance que los de la conciliación: {@code PREPARAR},
 * {@code CRUZAR}, {@code CLASIFICAR} y {@code CONTROLAR}. No normaliza, porque los insumos ya están leídos, ni calcula,
 * porque cada vale ya tiene su cálculo vigente desde la conciliación.
 */
@Configuration
public class ReprocesoJob {

    public static final String NOMBRE = "reprocesoErrores";

    /** Los pasos se construyen aquí y no son beans: así no compiten con los del job de conciliación. */
    @Bean(NOMBRE)
    Job reprocesoErrores(JobRepository repositorio, FalloDeLaCorrida fallo, PasosDelReproceso pasos) {
        return new JobBuilder(NOMBRE, repositorio)
                .listener(fallo)
                .start(ConciliacionJob.paso(
                        "PREPARAR",
                        repositorio,
                        contexto -> pasos.preparar(
                                ConciliacionJob.corrida(contexto),
                                contexto.getStepContext()
                                        .getStepExecution()
                                        .getJobExecution()
                                        .getJobInstanceId())))
                .next(ConciliacionJob.paso(
                        "CRUZAR", repositorio, contexto -> pasos.cruzar(ConciliacionJob.corrida(contexto))))
                .next(ConciliacionJob.paso(
                        "CLASIFICAR", repositorio, contexto -> pasos.clasificar(ConciliacionJob.corrida(contexto))))
                .next(ConciliacionJob.paso(
                        "CONTROLAR", repositorio, contexto -> pasos.controlar(ConciliacionJob.corrida(contexto))))
                .build();
    }
}
