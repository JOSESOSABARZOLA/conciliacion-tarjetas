package com.veris.conciliacion.batch.corrida;

import com.veris.conciliacion.batch.aplicacion.corrida.AvanceDelPaso;
import com.veris.conciliacion.batch.aplicacion.corrida.AvanceDelPaso.AvanceLeido;
import com.veris.conciliacion.batch.aplicacion.corrida.ClavesDelRegistro;
import java.time.Duration;
import java.time.LocalDateTime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.batch.core.ExitStatus;
import org.springframework.batch.core.listener.StepExecutionListener;
import org.springframework.batch.core.step.StepExecution;

/**
 * El contexto de los registros técnicos de cada paso de una corrida ({@code LOGGING_AND_OBSERVABILITY.md §3.2}): al
 * empezar, vuelve a colocar en el hilo que ejecuta el identificador de la corrida y pone el código del paso; al
 * terminar, registra el paso (RLG-04) y retira el código. El identificador de la corrida lo retira quien la ejecuta
 * ({@link EjecutorDeCorridas}), porque sus líneas siguen después del último paso.
 *
 * <p>Los pasos son tareas que escriben por bloques (DEC-057): lo que procesaron está en su avance ({@link
 * AvanceDelPaso}); los leídos, escritos y saltados de Spring Batch se registran igualmente.
 */
final class RegistroDelPaso implements StepExecutionListener {

    static final RegistroDelPaso INSTANCIA = new RegistroDelPaso();

    private static final Logger LOG = LoggerFactory.getLogger(RegistroDelPaso.class);

    private RegistroDelPaso() {}

    @Override
    public void beforeStep(StepExecution paso) {
        Long corrida = paso.getJobParameters().getLong(ConciliacionJob.PARAMETRO_CORRIDA);
        if (corrida != null) {
            MDC.put(ClavesDelRegistro.CORRIDA, corrida.toString());
        }
        MDC.put(ClavesDelRegistro.PASO, paso.getStepName());
    }

    @Override
    public ExitStatus afterStep(StepExecution paso) {
        try {
            AvanceLeido avance = AvanceDelPaso.de(paso);
            LOG.info(
                    "Paso {} terminado {} (RLG-04): procesados {} de {}; leídos {}, escritos {}, saltados {}; {} ms",
                    paso.getStepName(),
                    paso.getStatus(),
                    avance.procesados(),
                    avance.total(),
                    paso.getReadCount(),
                    paso.getWriteCount(),
                    paso.getSkipCount(),
                    duracion(paso).toMillis());
        } finally {
            MDC.remove(ClavesDelRegistro.PASO);
        }
        return paso.getExitStatus();
    }

    /** Desde que Spring Batch empezó el paso; aún no anota su fin cuando avisa a los oyentes. */
    private static Duration duracion(StepExecution paso) {
        LocalDateTime inicio = paso.getStartTime();
        return inicio == null ? Duration.ZERO : Duration.between(inicio, LocalDateTime.now());
    }
}
