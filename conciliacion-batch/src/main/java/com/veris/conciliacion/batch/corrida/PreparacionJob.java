package com.veris.conciliacion.batch.corrida;

import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * El job de la preparación del corte, la etapa 1 (AP-293; D-P1), con el identificador de la corrida como parámetro:
 * {@code PREPARAR}, {@code NORMALIZAR}, que además separa los rechazos del liquidador, {@code CALCULAR} y
 * {@code CONTROLAR}. No lee el reporte del ERP: al terminar, cada liquidación tiene sus sumas y se puede cruzar con el
 * estado de cuenta (etapa 2). Los vales válidos quedan esperando al banco.
 */
@Configuration
public class PreparacionJob {

    public static final String NOMBRE = "preparacion";

    /** Los pasos se construyen aquí y no son beans: así no compiten con los del job de conciliación. */
    @Bean(NOMBRE)
    Job preparacion(JobRepository repositorio, FalloDeLaCorrida fallo, PasosDeLaCorrida pasos) {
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
                .next(ConciliacionJob.paso("NORMALIZAR", repositorio, contexto -> {
                    long corrida = ConciliacionJob.corrida(contexto);
                    contexto.getStepContext()
                            .getStepExecution()
                            .getExecutionContext()
                            .putInt("vouchers", pasos.normalizar(corrida));
                    pasos.separarRechazos(corrida);
                }))
                .next(ConciliacionJob.paso(
                        "CALCULAR",
                        repositorio,
                        contexto -> contexto.getStepContext()
                                .getStepExecution()
                                .getJobExecution()
                                .getExecutionContext()
                                .putInt(
                                        ConciliacionJob.FORMULAS_INCUMPLIDAS,
                                        pasos.calcular(ConciliacionJob.corrida(contexto)))))
                .next(ConciliacionJob.paso(
                        "CONTROLAR",
                        repositorio,
                        contexto -> pasos.controlar(
                                ConciliacionJob.corrida(contexto),
                                contexto.getStepContext()
                                        .getStepExecution()
                                        .getJobExecution()
                                        .getExecutionContext()
                                        .getInt(ConciliacionJob.FORMULAS_INCUMPLIDAS, 0))))
                .build();
    }
}
