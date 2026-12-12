package com.veris.conciliacion.batch.corrida;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.SQLTransientConnectionException;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.CannotGetJdbcConnectionException;

@DisplayName("Registro del fallo de una corrida mientras la base no responde (HV-08; AP-343)")
class RegistroDelFalloTest {

    private static final long CORRIDA = 7L;

    private final RegistroDelFallo registro = new RegistroDelFallo(Duration.ofMillis(5), Duration.ofSeconds(5));

    @Test
    @DisplayName("CP-019-04-4 Si la base no responde, se reintenta y el fallo se registra cuando vuelve")
    void reintentaMientrasLaBaseNoResponde() {
        AtomicInteger intentos = new AtomicInteger();

        boolean registrado = registro.registrar(CORRIDA, () -> {
            if (intentos.incrementAndGet() <= 2) {
                throw sinConexion();
            }
        });

        assertThat(registrado).isTrue();
        assertThat(intentos).hasValue(3);
    }

    @Test
    @DisplayName("CP-019-04-4 Al agotar el máximo, deja de reintentar sin lanzar: lo cubre el arranque")
    void agotaElMaximo() {
        RegistroDelFallo corto = new RegistroDelFallo(Duration.ofMillis(5), Duration.ofMillis(50));
        AtomicInteger intentos = new AtomicInteger();

        boolean registrado = corto.registrar(CORRIDA, () -> {
            intentos.incrementAndGet();
            throw sinConexion();
        });

        assertThat(registrado).isFalse();
        assertThat(intentos.get()).isGreaterThan(1);
    }

    @Test
    @DisplayName("CP-019-04-4 Otro error no se reintenta ni se lanza")
    void otroErrorNoSeReintenta() {
        AtomicInteger intentos = new AtomicInteger();

        boolean registrado = registro.registrar(CORRIDA, () -> {
            intentos.incrementAndGet();
            throw new DataIntegrityViolationException("otro error");
        });

        assertThat(registrado).isFalse();
        assertThat(intentos).hasValue(1);
    }

    @Test
    @DisplayName("CP-019-04-4 Si se interrumpe el hilo, deja de reintentar y conserva la interrupción")
    void interrumpido() {
        AtomicInteger intentos = new AtomicInteger();
        Thread.currentThread().interrupt();
        try {
            boolean registrado = registro.registrar(CORRIDA, () -> {
                intentos.incrementAndGet();
                throw sinConexion();
            });

            assertThat(registrado).isFalse();
            assertThat(intentos).hasValue(1);
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
    }

    private static RuntimeException sinConexion() {
        return new CannotGetJdbcConnectionException(
                "sin conexión", new SQLTransientConnectionException("Connection is not available"));
    }
}
