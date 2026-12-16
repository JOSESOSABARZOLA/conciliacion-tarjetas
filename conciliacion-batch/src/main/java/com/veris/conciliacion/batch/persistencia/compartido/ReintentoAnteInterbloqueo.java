package com.veris.conciliacion.batch.persistencia.compartido;

import java.sql.SQLException;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Repite una transacción entera si PostgreSQL la aborta por interbloqueo o por un conflicto de serialización, hasta
 * {@link #INTENTOS} veces (ficha B1-a del documento 20; AP-383). La transacción abortada no dejó nada, así que repetirla
 * da lo mismo que si hubiera salido a la primera. Solo sirve para transacciones que se pueden repetir así: las que
 * registran lo que ya se leyó.
 */
@Component
public class ReintentoAnteInterbloqueo {

    private static final Logger LOG = LoggerFactory.getLogger(ReintentoAnteInterbloqueo.class);

    static final int INTENTOS = 3;

    /** Interbloqueo o conflicto de serialización. */
    private static final Set<String> SE_REPITE = Set.of("40P01", "40001");

    private final DataSource baseDeDatos;

    public ReintentoAnteInterbloqueo(DataSource baseDeDatos) {
        this.baseDeDatos = baseDeDatos;
    }

    /**
     * Ejecuta la transacción y la repite si la abortó un interbloqueo.
     *
     * @param que lo que registra, para el registro de la aplicación
     * @param transaccion abre su propia transacción y la termina
     * @throws IllegalStateException si se llama con una transacción abierta: no se repetiría entera
     */
    public <T> T ejecutar(String que, Supplier<T> transaccion) {
        if (TransactionSynchronizationManager.hasResource(baseDeDatos)) {
            throw new IllegalStateException("Se repite la transacción entera: " + que + " se llama sin transacción");
        }
        for (int intento = 1; ; intento++) {
            try {
                return transaccion.get();
            } catch (DataAccessException e) {
                if (intento >= INTENTOS
                        || estadoSql(e).filter(SE_REPITE::contains).isEmpty()) {
                    throw e;
                }
                LOG.warn(
                        "{}: PostgreSQL abortó la transacción por un interbloqueo; se repite (intento {} de {})",
                        que,
                        intento + 1,
                        INTENTOS);
            }
        }
    }

    private static Optional<String> estadoSql(DataAccessException error) {
        return error.getMostSpecificCause() instanceof SQLException sql
                ? Optional.ofNullable(sql.getSQLState())
                : Optional.empty();
    }
}
