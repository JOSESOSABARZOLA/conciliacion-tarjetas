package com.veris.conciliacion.batch.corrida;

import com.veris.conciliacion.batch.aplicacion.corrida.CorridaService;
import com.veris.conciliacion.core.parsing.LecturaNoValida;
import java.net.SocketTimeoutException;
import java.sql.SQLException;
import java.sql.SQLTransientConnectionException;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.listener.JobExecutionListener;
import org.springframework.batch.core.step.StepExecution;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.stereotype.Component;

/**
 * Un job de conciliación que no termina bien deja su corrida {@code FALLIDA}: un error técnico no se salta (§7.1;
 * SEC-112). Nunca queda una corrida en ejecución sin job (§7.2 p. 3).
 */
@Component
public class FalloDeLaCorrida implements JobExecutionListener {

    static final String FALLO_DE_UN_PASO = "Falló un paso del job: ";

    /** Lo que hay que hacer tras perder la conexión con la base (HV-07): lo confirmado se conserva (VOL-09). */
    static final String CONEXION_PERDIDA = "se perdió la conexión con la base de datos";

    static final String RELANZAR = ". Lance otra corrida del corte cuando la base responda";

    /** Sesión terminada por quien administra la base, por un apagado o por un reinicio de PostgreSQL. */
    private static final Set<String> SESION_TERMINADA = Set.of("57P01", "57P02", "57P03");

    /** La clase de SQLState de los errores de conexión. */
    private static final String ERROR_DE_CONEXION = "08";

    /** Una cadena de causas más larga no es de un error de conexión que haya que reconocer. */
    private static final int PROFUNDIDAD = 20;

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
        corridas.fallar(corrida, motivo(ejecucion));
    }

    /**
     * El motivo de un job que no terminó bien. Si se perdió la conexión con la base, lo dice con el paso en que pasó
     * y qué hacer (HV-07); si no, el del primer error, como {@link #motivo(Throwable)}.
     */
    static String motivo(JobExecution ejecucion) {
        List<Throwable> errores = ejecucion.getAllFailureExceptions();
        if (errores.stream().anyMatch(FalloDeLaCorrida::perdidaDeConexion)) {
            return FALLO_DE_UN_PASO
                    + CONEXION_PERDIDA
                    + pasoFallido(ejecucion).map(paso -> " en el paso " + paso).orElse("")
                    + RELANZAR;
        }
        return FALLO_DE_UN_PASO
                + errores.stream()
                        .findFirst()
                        .map(FalloDeLaCorrida::motivo)
                        .orElse("el job terminó " + ejecucion.getStatus());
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

    /**
     * Si el error, o alguna de sus causas, es de la conexión con la base: no se pudo conseguir, se cortó, o la base no
     * respondió en el tiempo máximo de espera (HV-08). Un error de la consulta o de los datos no lo es.
     */
    static boolean perdidaDeConexion(Throwable error) {
        Throwable causa = error;
        for (int nivel = 0; causa != null && nivel < PROFUNDIDAD; nivel++) {
            if (causa instanceof SQLTransientConnectionException
                    || causa instanceof CannotGetJdbcConnectionException
                    || causa instanceof SocketTimeoutException
                    || causa instanceof SQLException sql && deConexion(sql.getSQLState())) {
                return true;
            }
            causa = causa.getCause() == causa ? null : causa.getCause();
        }
        return false;
    }

    private static boolean deConexion(String estado) {
        return estado != null && (estado.startsWith(ERROR_DE_CONEXION) || SESION_TERMINADA.contains(estado));
    }

    /** El paso que falló: su nombre es el código del avance, sin datos. */
    private static Optional<String> pasoFallido(JobExecution ejecucion) {
        return ejecucion.getStepExecutions().stream()
                .filter(paso -> !paso.getFailureExceptions().isEmpty())
                .map(StepExecution::getStepName)
                .findFirst();
    }
}
