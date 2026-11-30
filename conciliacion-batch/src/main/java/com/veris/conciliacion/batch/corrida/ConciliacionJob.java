package com.veris.conciliacion.batch.corrida;

import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.scope.context.ChunkContext;
import org.springframework.batch.core.step.Step;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.infrastructure.item.ExecutionContext;
import org.springframework.batch.infrastructure.repeat.RepeatStatus;
import org.springframework.batch.infrastructure.support.transaction.ResourcelessTransactionManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * El job de conciliación (BACKEND_COMPONENT_DESIGN §7.1; DEC-024), con el identificador de la corrida como parámetro.
 * Sus pasos, en el orden de D-06, llevan el código del avance: {@code PREPARAR}, {@code NORMALIZAR}, {@code CRUZAR},
 * {@code CALCULAR}, {@code CLASIFICAR} y {@code CONTROLAR}. El estado de cuenta queda fuera del 04-dic (DEC-059).
 *
 * <p>Cada paso es una tarea sin transacción propia: escribe en bloques, cada uno en su transacción, a través de los
 * dueños de cada tabla (DEC-057; {@link PasosDeLaCorrida}).
 */
@Configuration
public class ConciliacionJob {

    public static final String NOMBRE = "conciliacion";
    public static final String PARAMETRO_CORRIDA = "corridaId";

    static final String FORMULAS_INCUMPLIDAS = "formulas_incumplidas";

    @Bean(NOMBRE)
    Job conciliacion(
            JobRepository repositorio,
            FalloDeLaCorrida fallo,
            Step pasoPreparar,
            Step pasoNormalizar,
            Step pasoCruzar,
            Step pasoCalcular,
            Step pasoClasificar,
            Step pasoControlar) {
        return new JobBuilder(NOMBRE, repositorio)
                .listener(fallo)
                .start(pasoPreparar)
                .next(pasoNormalizar)
                .next(pasoCruzar)
                .next(pasoCalcular)
                .next(pasoClasificar)
                .next(pasoControlar)
                .build();
    }

    @Bean
    Step pasoPreparar(JobRepository repositorio, PasosDeLaCorrida pasos) {
        return paso(
                "PREPARAR",
                repositorio,
                contexto -> pasos.preparar(
                        corrida(contexto),
                        contexto.getStepContext()
                                .getStepExecution()
                                .getJobExecution()
                                .getJobInstanceId()));
    }

    @Bean
    Step pasoNormalizar(JobRepository repositorio, PasosDeLaCorrida pasos) {
        return paso(
                "NORMALIZAR",
                repositorio,
                contexto -> resumen(contexto).putInt("vouchers", pasos.normalizar(corrida(contexto))));
    }

    @Bean
    Step pasoCruzar(JobRepository repositorio, PasosDeLaCorrida pasos) {
        return paso("CRUZAR", repositorio, contexto -> pasos.cruzar(corrida(contexto)));
    }

    @Bean
    Step pasoCalcular(JobRepository repositorio, PasosDeLaCorrida pasos) {
        return paso(
                "CALCULAR",
                repositorio,
                contexto -> contexto.getStepContext()
                        .getStepExecution()
                        .getJobExecution()
                        .getExecutionContext()
                        .putInt(FORMULAS_INCUMPLIDAS, pasos.calcular(corrida(contexto))));
    }

    @Bean
    Step pasoClasificar(JobRepository repositorio, PasosDeLaCorrida pasos) {
        return paso("CLASIFICAR", repositorio, contexto -> pasos.clasificar(corrida(contexto)));
    }

    @Bean
    Step pasoControlar(JobRepository repositorio, PasosDeLaCorrida pasos) {
        return paso(
                "CONTROLAR",
                repositorio,
                contexto -> pasos.controlar(
                        corrida(contexto),
                        contexto.getStepContext()
                                .getStepExecution()
                                .getJobExecution()
                                .getExecutionContext()
                                .getInt(FORMULAS_INCUMPLIDAS, 0)));
    }

    /** Lo que hace un paso con su contexto. */
    @FunctionalInterface
    interface Accion {
        void ejecutar(ChunkContext contexto);
    }

    private static Step paso(String codigo, JobRepository repositorio, Accion accion) {
        return new StepBuilder(codigo, repositorio)
                .tasklet(
                        (contribucion, contexto) -> {
                            accion.ejecutar(contexto);
                            return RepeatStatus.FINISHED;
                        },
                        // Cada bloque abre su propia transacción: un paso largo no retiene una sola
                        new ResourcelessTransactionManager())
                .build();
    }

    static long corrida(ChunkContext contexto) {
        return ((Number) contexto.getStepContext().getJobParameters().get(PARAMETRO_CORRIDA)).longValue();
    }

    private static ExecutionContext resumen(ChunkContext contexto) {
        return contexto.getStepContext().getStepExecution().getExecutionContext();
    }
}
