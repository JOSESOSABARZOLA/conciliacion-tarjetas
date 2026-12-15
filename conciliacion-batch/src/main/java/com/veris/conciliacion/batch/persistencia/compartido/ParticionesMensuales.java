package com.veris.conciliacion.batch.persistencia.compartido;

import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Crea las particiones mensuales que falten (PMD-09; función de V002), cada una en su propia transacción corta y
 * <b>antes</b> de abrir la transacción que escribe (HV-12).
 *
 * <p>Crear una partición bloquea la tabla particionada y las tablas a las que apuntan sus claves foráneas. Si se crea
 * dentro de la transacción que ya insertó liquidaciones, dos corridas que estrenan mes se bloquean una a la otra y
 * PostgreSQL aborta una por interbloqueo. Aquí la transacción que crea la partición no escribe nada más, y su espera de
 * cada bloqueo dura menos que la que PostgreSQL deja pasar antes de buscar interbloqueos ({@code deadlock_timeout}, 1 s
 * por omisión): si choca con una corrida que escribe, es ella la que suelta lo que tiene y reintenta, y la corrida
 * sigue. Si otra transacción la crea a la vez, ya está hecha.
 */
@Component
public class ParticionesMensuales {

    private static final Logger LOG = LoggerFactory.getLogger(ParticionesMensuales.class);

    /** Las tablas particionadas por mes. */
    public enum Tabla {
        TRANSACCIONES_CANONICAS("transacciones_canonicas"),
        PARTIDAS_ESTADO_CUENTA("partidas_estado_cuenta");

        private final String nombre;

        Tabla(String nombre) {
            this.nombre = nombre;
        }
    }

    /** Cuánto se sigue reintentando: lo que dura, con holgura, la transacción más larga de una corrida que escribe. */
    static final Duration REINTENTOS = Duration.ofMinutes(2);

    static final Duration ESPERA = Duration.ofMillis(250);

    /** Cuánto espera cada bloqueo: menos que {@code deadlock_timeout}, para no ser parte de un interbloqueo. */
    static final String LIMITE_DEL_BLOQUEO = "SET LOCAL lock_timeout = '500ms'";

    /** La tabla ya existe, o su tipo: otra transacción la creó a la vez. */
    private static final Set<String> YA_EXISTE = Set.of("42P07", "23505");

    /** La espera de un bloqueo se agotó, un interbloqueo o un conflicto de serialización: se reintenta. */
    private static final Set<String> SE_REINTENTA = Set.of("55P03", "40P01", "40001");

    private final JdbcClient jdbc;
    private final DataSource baseDeDatos;
    private final TransactionTemplate transaccion;

    public ParticionesMensuales(JdbcClient jdbc, DataSource baseDeDatos, PlatformTransactionManager transacciones) {
        this.jdbc = jdbc;
        this.baseDeDatos = baseDeDatos;
        this.transaccion = new TransactionTemplate(transacciones);
        this.transaccion.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * Crea, si falta, la partición del mes de cada fecha.
     *
     * @throws IllegalStateException si se llama con una transacción abierta: lo que esa transacción ya bloqueó puede
     *     impedir crear la partición
     */
    public void asegurar(Tabla tabla, Collection<LocalDate> fechas) {
        // La conexión de una transacción abierta (JDBC o JPA) queda ligada a su DataSource
        if (TransactionSynchronizationManager.hasResource(baseDeDatos)) {
            throw new IllegalStateException(
                    "Las particiones se crean antes de abrir la transacción que escribe en " + tabla.nombre);
        }
        TreeSet<LocalDate> meses = new TreeSet<>();
        fechas.forEach(fecha -> meses.add(fecha.withDayOfMonth(1)));
        meses.forEach(mes -> crear(tabla, mes));
    }

    private void crear(Tabla tabla, LocalDate mes) {
        Instant limite = Instant.now().plus(REINTENTOS);
        for (int intento = 1; ; intento++) {
            try {
                transaccion.executeWithoutResult(estado -> {
                    jdbc.sql(LIMITE_DEL_BLOQUEO).update();
                    jdbc.sql("SELECT fn_asegurar_particion_mensual(:tabla, :mes)")
                            .param("tabla", tabla.nombre)
                            .param("mes", mes)
                            .query((fila, n) -> 1)
                            .list();
                });
                return;
            } catch (DataAccessException e) {
                if (estadoSql(e).filter(YA_EXISTE::contains).isPresent()) {
                    return;
                }
                if (estadoSql(e).filter(SE_REINTENTA::contains).isEmpty()
                        || Instant.now().isAfter(limite)) {
                    throw e;
                }
                LOG.info(
                        "La partición de {} del mes {} espera a otra transacción (intento {}): se reintenta",
                        tabla.nombre,
                        mes,
                        intento);
                esperar(ESPERA.multipliedBy(Math.min(intento, 8)));
            }
        }
    }

    private static Optional<String> estadoSql(DataAccessException error) {
        return error.getMostSpecificCause() instanceof SQLException sql
                ? Optional.ofNullable(sql.getSQLState())
                : Optional.empty();
    }

    private static void esperar(Duration espera) {
        try {
            Thread.sleep(espera);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Se interrumpió la espera para crear una partición", e);
        }
    }
}
