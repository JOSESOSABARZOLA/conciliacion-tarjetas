package com.veris.conciliacion.batch.jobs;

import com.veris.conciliacion.batch.ingestion.RecepcionSftpService;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.Step;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.infrastructure.item.ExecutionContext;
import org.springframework.batch.infrastructure.repeat.RepeatStatus;
import org.springframework.batch.infrastructure.support.transaction.ResourcelessTransactionManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * La recepción por SFTP como job de Spring Batch de un solo paso (DEC-024; BACKEND_COMPONENT_DESIGN §7.3). El paso no
 * abre una transacción de base de datos: cada archivo se recibe y se valida en las suyas (TRX-01, TRX-02), y uno que
 * falla no deshace los demás.
 */
@Configuration
public class RecepcionSftpJob {

    public static final String NOMBRE = "recepcionSftp";

    @Bean
    Job recepcionSftp(JobRepository repositorio, Step revisarCanal) {
        return new JobBuilder(NOMBRE, repositorio).start(revisarCanal).build();
    }

    @Bean
    Step revisarCanal(JobRepository repositorio, RecepcionSftpService recepcion) {
        return new StepBuilder("revisarCanal", repositorio)
                .tasklet(
                        (contribucion, contexto) -> {
                            ExecutionContext resumen =
                                    contexto.getStepContext().getStepExecution().getExecutionContext();
                            recepcion
                                    .revisar()
                                    .forEach((desenlace, cuantos) -> resumen.putInt(desenlace.name(), cuantos));
                            return RepeatStatus.FINISHED;
                        },
                        new ResourcelessTransactionManager())
                .build();
    }
}
