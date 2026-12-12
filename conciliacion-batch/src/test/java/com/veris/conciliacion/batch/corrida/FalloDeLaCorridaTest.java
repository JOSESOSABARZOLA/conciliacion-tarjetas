package com.veris.conciliacion.batch.corrida;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.UncheckedIOException;
import java.net.SocketTimeoutException;
import java.sql.SQLException;
import java.sql.SQLTransientConnectionException;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.JobInstance;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.step.StepExecution;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.orm.jpa.JpaSystemException;

@DisplayName("Motivo del fallo de una corrida (HV-07; AP-343)")
class FalloDeLaCorridaTest {

    /** Lo que trae el texto de un error técnico y nunca debe llegar al motivo. */
    private static final String DATO = "vale 4111-0000";

    private static final String CONEXION_EN_CRUZAR = "Falló un paso del job: se perdió la conexión con la base de datos"
            + " en el paso CRUZAR. Lance otra corrida del corte cuando la base responda";

    static Stream<RuntimeException> perdidasDeConexion() {
        return Stream.of(
                // La sesión cortada por quien administra la base (VOL-09 «cortar»)
                new JpaSystemException(new RuntimeException(
                        DATO,
                        new SQLException("terminating connection due to administrator command " + DATO, "57P01"))),
                // La base no respondió en el tiempo máximo de espera (HV-08)
                new DataAccessResourceFailureException(
                        DATO,
                        new SQLException(
                                "An I/O error occurred while sending to the backend " + DATO,
                                "08006",
                                new SocketTimeoutException("Read timed out"))),
                // El pool no consiguió conexión
                new CannotGetJdbcConnectionException(
                        DATO,
                        new SQLTransientConnectionException("Connection is not available, request timed out " + DATO)),
                new UncheckedIOException(new SocketTimeoutException(DATO)));
    }

    @ParameterizedTest(name = "CP-019-04-2 Se perdió la conexión ({0}): el motivo lo dice, con el paso y sin datos")
    @MethodSource("perdidasDeConexion")
    void perdidaDeConexion(RuntimeException error) {
        JobExecution ejecucion = fallida("CRUZAR", error);

        assertThat(FalloDeLaCorrida.perdidaDeConexion(error)).isTrue();
        assertThat(FalloDeLaCorrida.motivo(ejecucion))
                .isEqualTo(CONEXION_EN_CRUZAR)
                .doesNotContain(DATO);
    }

    @Test
    @DisplayName(
            "CP-019-04-2 Sin el paso, o si el job no llegó a terminar, el motivo dice qué hacer sin decir que no se"
                    + " lanzó")
    void perdidaDeConexionSinPaso() {
        RuntimeException error = perdidasDeConexion().findFirst().orElseThrow();
        JobExecution sinPaso = ejecucion();
        sinPaso.addFailureException(error);

        assertThat(FalloDeLaCorrida.motivo(sinPaso))
                .isEqualTo("Falló un paso del job: se perdió la conexión con la base de datos. Lance otra corrida del"
                        + " corte cuando la base responda");
        assertThat(LanzadorCorrida.motivoSinJob(error))
                .isEqualTo("La corrida se detuvo: se perdió la conexión con la base de datos. Lance otra corrida del"
                        + " corte cuando la base responda");
    }

    @Test
    @DisplayName("CP-019-04-3 Otro error técnico sigue dando solo su clase, y los mensajes propios no cambian")
    void otrosErrores() {
        DataIntegrityViolationException duplicado =
                new DataIntegrityViolationException(DATO, new SQLException("duplicate key " + DATO, "23505"));
        DataAccessResourceFailureException discoLleno = new DataAccessResourceFailureException(
                DATO, new SQLException("could not extend file " + DATO, "53100"));
        DataAccessResourceFailureException cancelada =
                new DataAccessResourceFailureException(DATO, new SQLException("canceling statement " + DATO, "57014"));

        assertThat(FalloDeLaCorrida.motivo(fallida("CRUZAR", duplicado)))
                .isEqualTo("Falló un paso del job: DataIntegrityViolationException");
        assertThat(FalloDeLaCorrida.motivo(fallida("CONTROLAR", discoLleno)))
                .isEqualTo("Falló un paso del job: DataAccessResourceFailureException");
        assertThat(FalloDeLaCorrida.perdidaDeConexion(cancelada)).isFalse();
        assertThat(FalloDeLaCorrida.motivo(fallida("NORMALIZAR", new IllegalStateException("El pack no está"))))
                .isEqualTo("Falló un paso del job: El pack no está");
        assertThat(LanzadorCorrida.motivoSinJob(new IllegalArgumentException(DATO)))
                .isEqualTo("No se pudo lanzar el job: IllegalArgumentException");

        JobExecution detenida = ejecucion();
        detenida.setStatus(BatchStatus.STOPPED);
        assertThat(FalloDeLaCorrida.motivo(detenida)).isEqualTo("Falló un paso del job: el job terminó STOPPED");
    }

    @Test
    @DisplayName("CP-019-04-3 Una cadena de causas circular no se recorre sin fin")
    void causasCirculares() {
        RuntimeException primera = new RuntimeException(DATO);
        RuntimeException segunda = new RuntimeException(DATO, primera);
        primera.initCause(segunda);

        assertThat(FalloDeLaCorrida.perdidaDeConexion(primera)).isFalse();
    }

    private static JobExecution fallida(String paso, Throwable error) {
        JobExecution ejecucion = ejecucion();
        StepExecution fallido = new StepExecution(2L, paso, ejecucion);
        fallido.addFailureException(error);
        ejecucion.addStepExecution(new StepExecution(1L, "PREPARAR", ejecucion));
        ejecucion.addStepExecution(fallido);
        return ejecucion;
    }

    private static JobExecution ejecucion() {
        JobExecution ejecucion = new JobExecution(
                1L,
                new JobInstance(1L, ConciliacionJob.NOMBRE),
                new JobParametersBuilder()
                        .addLong(ConciliacionJob.PARAMETRO_CORRIDA, 7L)
                        .toJobParameters());
        ejecucion.setStatus(BatchStatus.FAILED);
        return ejecucion;
    }
}
