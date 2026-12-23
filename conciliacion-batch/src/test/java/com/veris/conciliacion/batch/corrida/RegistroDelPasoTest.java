package com.veris.conciliacion.batch.corrida;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.veris.conciliacion.batch.aplicacion.corrida.ClavesDelRegistro;
import java.time.LocalDateTime;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.JobInstance;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.step.StepExecution;

/** El contexto de los registros técnicos de cada paso de una corrida y la línea de su fin (RNF-060; RLG-04). */
@DisplayName("Registro de los pasos de una corrida (RNF-060; RLG-04)")
class RegistroDelPasoTest {

    /** Guarda cada línea con el MDC del momento en que se escribió. */
    private final ListAppender<ILoggingEvent> lineas = new ListAppender<>() {
        @Override
        protected void append(ILoggingEvent linea) {
            linea.prepareForDeferredProcessing();
            super.append(linea);
        }
    };

    private final Logger registro = (Logger) LoggerFactory.getLogger(RegistroDelPaso.class);

    @BeforeEach
    void escuchar() {
        lineas.start();
        registro.addAppender(lineas);
    }

    @AfterEach
    void dejarDeEscuchar() {
        registro.detachAppender(lineas);
        MDC.clear();
    }

    @Test
    @DisplayName("CP-RNF060-2 Cada paso pone en el registro su código y el de su corrida; al terminar se registra con"
            + " ellos y retira su código")
    void pasoEnElRegistro() {
        StepExecution paso = paso("CRUZAR", 7L);

        RegistroDelPaso.INSTANCIA.beforeStep(paso);

        assertThat(MDC.get(ClavesDelRegistro.CORRIDA)).isEqualTo("7");
        assertThat(MDC.get(ClavesDelRegistro.PASO)).isEqualTo("CRUZAR");

        paso.setStatus(BatchStatus.COMPLETED);
        RegistroDelPaso.INSTANCIA.afterStep(paso);

        assertThat(lineas.list).singleElement().satisfies(linea -> {
            assertThat(linea.getLevel()).isEqualTo(Level.INFO);
            assertThat(linea.getFormattedMessage())
                    .startsWith("Paso CRUZAR terminado COMPLETED (RLG-04): procesados 0 de 0; leídos 0");
            assertThat(linea.getMDCPropertyMap())
                    .containsEntry(ClavesDelRegistro.CORRIDA, "7")
                    .containsEntry(ClavesDelRegistro.PASO, "CRUZAR");
        });
        assertThat(MDC.get(ClavesDelRegistro.PASO)).isNull();
        assertThat(MDC.get(ClavesDelRegistro.CORRIDA))
                .as("la corrida la retira quien la ejecuta: sus líneas siguen tras el último paso")
                .isEqualTo("7");
    }

    @Test
    @DisplayName("CP-RNF060-2 Un paso fallido también se registra y retira su código")
    void pasoFallido() {
        StepExecution paso = paso("NORMALIZAR", 8L);
        RegistroDelPaso.INSTANCIA.beforeStep(paso);
        paso.setStatus(BatchStatus.FAILED);

        RegistroDelPaso.INSTANCIA.afterStep(paso);

        assertThat(lineas.list)
                .singleElement()
                .extracting(ILoggingEvent::getFormattedMessage)
                .asString()
                .startsWith("Paso NORMALIZAR terminado FAILED (RLG-04)");
        assertThat(MDC.get(ClavesDelRegistro.PASO)).isNull();
    }

    private static StepExecution paso(String codigo, long corrida) {
        JobExecution ejecucion = new JobExecution(
                1L,
                new JobInstance(1L, ConciliacionJob.NOMBRE),
                new JobParametersBuilder()
                        .addLong(ConciliacionJob.PARAMETRO_CORRIDA, corrida)
                        .toJobParameters());
        StepExecution paso = new StepExecution(1L, codigo, ejecucion);
        paso.setStartTime(LocalDateTime.now());
        return paso;
    }
}
