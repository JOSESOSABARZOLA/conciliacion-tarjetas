package com.veris.conciliacion.batch.corrida;

import com.veris.conciliacion.batch.aplicacion.corrida.CorridaService;
import com.veris.conciliacion.core.parsing.LecturaNoValida;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.listener.JobExecutionListener;
import org.springframework.stereotype.Component;

/**
 * Un job de conciliación que no termina bien deja su corrida {@code FALLIDA}: un error técnico no se salta (§7.1;
 * SEC-112). Nunca queda una corrida en ejecución sin job (§7.2 p. 3).
 */
@Component
public class FalloDeLaCorrida implements JobExecutionListener {

    private final CorridaService corridas;

    public FalloDeLaCorrida(CorridaService corridas) {
        this.corridas = corridas;
    }

    @Override
    public void afterJob(JobExecution ejecucion) {
        Long corrida = ejecucion.getJobParameters().getLong(ConciliacionJob.PARAMETRO_CORRIDA);
        if (ejecucion.getStatus() == BatchStatus.COMPLETED || corrida == null) {
            return;
        }
        String causa = ejecucion.getAllFailureExceptions().stream()
                .findFirst()
                .map(FalloDeLaCorrida::motivo)
                .orElse("el job terminó " + ejecucion.getStatus());
        corridas.fallar(corrida, "Falló un paso del job: " + causa);
    }

    /**
     * El motivo, sin datos de los archivos: el mensaje solo si es nuestro; de un error técnico, solo su clase. El
     * detalle queda en el registro de la aplicación.
     */
    static String motivo(Throwable error) {
        if (error instanceof IllegalStateException || error instanceof LecturaNoValida) {
            return error.getMessage();
        }
        return error.getClass().getSimpleName();
    }
}
