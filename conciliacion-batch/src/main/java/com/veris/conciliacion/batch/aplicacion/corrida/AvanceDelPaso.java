package com.veris.conciliacion.batch.aplicacion.corrida;

import com.veris.conciliacion.core.puertos.Reloj;
import java.time.Instant;
import java.util.Comparator;
import java.util.Optional;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.JobInstance;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.scope.context.StepContext;
import org.springframework.batch.core.scope.context.StepSynchronizationManager;
import org.springframework.batch.core.step.StepExecution;
import org.springframework.batch.infrastructure.item.ExecutionContext;
import org.springframework.stereotype.Component;

/**
 * El avance del paso en curso de una corrida, en los metadatos del paso de Spring Batch (BACKEND_COMPONENT_DESIGN
 * §7.1: {@code procesados} y {@code total} de los metadatos del paso): los pasos lo anotan bloque a bloque y el avance
 * de la corrida lo lee (OPA-016; AP-221). Se guarda en el contexto de ejecución del paso, que se escribe sin tocar la
 * versión del paso, para no chocar con lo que Spring Batch escribe al terminarlo.
 *
 * <p>Fuera de un job, como en las pruebas que llaman a los pasos directamente, anotar no hace nada.
 */
@Component
public class AvanceDelPaso {

    static final String PROCESADOS = "avance.procesados";
    static final String TOTAL = "avance.total";
    static final String INICIO = "avance.inicio";
    static final String ACTUALIZADO = "avance.actualizado";

    private final JobRepository repositorio;
    private final Reloj reloj;

    public AvanceDelPaso(JobRepository repositorio, Reloj reloj) {
        this.repositorio = repositorio;
        this.reloj = reloj;
    }

    /** El paso en curso empieza a trabajar sobre {@code total} elementos. */
    public void iniciar(int total) {
        pasoEnCurso().ifPresent(paso -> {
            long ahora = reloj.ahora().toEpochMilli();
            ExecutionContext contexto = paso.getExecutionContext();
            contexto.putInt(TOTAL, total);
            contexto.putInt(PROCESADOS, 0);
            contexto.putLong(INICIO, ahora);
            contexto.putLong(ACTUALIZADO, ahora);
            repositorio.updateExecutionContext(paso);
        });
    }

    /** El paso en curso terminó {@code cantidad} elementos más. */
    public void sumar(int cantidad) {
        pasoEnCurso().ifPresent(paso -> {
            ExecutionContext contexto = paso.getExecutionContext();
            contexto.putInt(PROCESADOS, contexto.getInt(PROCESADOS, 0) + cantidad);
            contexto.putLong(ACTUALIZADO, reloj.ahora().toEpochMilli());
            repositorio.updateExecutionContext(paso);
        });
    }

    /**
     * El último paso que empezó la última ejecución del job.
     *
     * @param paso el código del paso ({@code PREPARAR} … {@code CONTROLAR})
     * @param terminado si Spring Batch ya lo dio por completado
     * @param inicio cuándo empezó a procesar, si ya lo anotó
     * @param actualizado la última anotación, si hay alguna
     */
    public record AvanceLeido(
            String paso,
            boolean terminado,
            int procesados,
            int total,
            Optional<Instant> inicio,
            Optional<Instant> actualizado) {}

    /** El avance que dejó el job de una corrida; vacío si el job aún no tiene pasos. */
    public Optional<AvanceLeido> leer(long jobInstanceId) {
        JobInstance instancia = repositorio.getJobInstance(jobInstanceId);
        if (instancia == null) {
            return Optional.empty();
        }
        JobExecution ultima = repositorio.getLastJobExecution(instancia);
        if (ultima == null) {
            return Optional.empty();
        }
        return repositorio.getJobExecution(ultima.getId()).getStepExecutions().stream()
                .max(Comparator.comparingLong(StepExecution::getId))
                .map(AvanceDelPaso::de);
    }

    /** El avance que anotó un paso, también al terminarlo (RLG-04). */
    public static AvanceLeido de(StepExecution paso) {
        ExecutionContext contexto = paso.getExecutionContext();
        return new AvanceLeido(
                paso.getStepName(),
                paso.getStatus() == BatchStatus.COMPLETED,
                contexto.getInt(PROCESADOS, 0),
                contexto.getInt(TOTAL, 0),
                instante(contexto, INICIO),
                instante(contexto, ACTUALIZADO));
    }

    private static Optional<Instant> instante(ExecutionContext contexto, String clave) {
        return contexto.containsKey(clave)
                ? Optional.of(Instant.ofEpochMilli(contexto.getLong(clave)))
                : Optional.empty();
    }

    private static Optional<StepExecution> pasoEnCurso() {
        return Optional.ofNullable(StepSynchronizationManager.getContext()).map(StepContext::getStepExecution);
    }
}
