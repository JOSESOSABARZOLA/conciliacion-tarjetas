package com.veris.conciliacion.batch.persistencia.compartido;

import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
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
 * <p>Crear una partición bloquea la tabla particionada y, después, las tablas a las que apuntan sus claves foráneas, que
 * son las mismas en las que escribe una corrida. Dos reglas evitan que eso pare las corridas (AP-383):
 *
 * <ul>
 *   <li><b>Turno.</b> Las transacciones que registran vales o movimientos piden el turno compartido al empezar
 *       ({@link #turnoParaEscribir()}), y quien crea una partición lo pide exclusivo. Entra cuando terminan las que
 *       están registrando, y las que llegan después esperan detrás de él sin tener nada bloqueado. Sin turno, con
 *       varias corridas grandes a la vez, siempre había una registrando y la partición no llegaba a crearse.
 *   <li><b>Esperas cortas.</b> Cada bloqueo de la creación espera como mucho {@link #LIMITE_DEL_BLOQUEO}. Quien se pone
 *       en cola detrás de la creación empieza a esperar antes que ella, y PostgreSQL busca interbloqueos cuando una
 *       espera llega a {@code deadlock_timeout} (1 s por omisión): las dos esperas de la creación, la de la tabla
 *       particionada y la siguiente, tienen que sumar bastante menos. Así es la creación la que suelta lo que tiene y
 *       reintenta, y la otra transacción sigue.
 * </ul>
 *
 * <p>Si otra transacción crea la partición a la vez, ya está hecha.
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

        /** El nombre que le da la función de V002 a la partición del mes. */
        String particion(LocalDate mes) {
            return nombre + "_" + mes.format(DateTimeFormatter.ofPattern("yyyyMM"));
        }
    }

    /**
     * Cuánto se sigue reintentando, contando la espera del turno: lo que dura, con holgura, la transacción más larga que
     * registra vales con siete corridas grandes a la vez.
     */
    static final Duration REINTENTOS = Duration.ofMinutes(5);

    static final Duration ESPERA = Duration.ofMillis(250);

    /** Cuánto espera cada bloqueo de la creación: dos esperas seguidas suman menos de la mitad de deadlock_timeout. */
    static final String LIMITE_DEL_BLOQUEO = "SET LOCAL lock_timeout = '200ms'";

    /** Clase de los bloqueos consultivos del turno, como las de AP-369 y AP-372; uno solo para las dos tablas. */
    private static final int CLASE_DEL_TURNO = 383;

    private static final int TURNO = 1;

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
        if (conTransaccion()) {
            throw new IllegalStateException(
                    "Las particiones se crean antes de abrir la transacción que escribe en " + tabla.nombre);
        }
        TreeSet<LocalDate> meses = new TreeSet<>();
        fechas.forEach(fecha -> meses.add(fecha.withDayOfMonth(1)));
        meses.stream().filter(mes -> !existe(tabla, mes)).forEach(mes -> crear(tabla, mes));
    }

    /**
     * Pide el turno compartido de escritura: mientras dure la transacción, nadie crea una partición. Va antes que
     * cualquier otra sentencia de la transacción que registra, para esperar sin tener nada bloqueado.
     *
     * @throws IllegalStateException si se llama sin transacción: el turno se soltaría enseguida
     */
    public void turnoParaEscribir() {
        if (!conTransaccion()) {
            throw new IllegalStateException("El turno de escritura se pide dentro de la transacción que registra");
        }
        jdbc.sql("SELECT pg_advisory_xact_lock_shared(:clase, :turno)")
                .param("clase", CLASE_DEL_TURNO)
                .param("turno", TURNO)
                .query()
                .singleRow();
    }

    // La conexión de una transacción abierta (JDBC o JPA) queda ligada a su DataSource
    private boolean conTransaccion() {
        return TransactionSynchronizationManager.hasResource(baseDeDatos);
    }

    // En su propia transacción: fuera de una, dentro de un paso de Spring Batch, la conexión quedaría ligada al hilo
    // hasta el final del paso, como si la transacción que registra ya estuviera abierta
    private boolean existe(Tabla tabla, LocalDate mes) {
        return Boolean.TRUE.equals(transaccion.execute(estado -> jdbc.sql("SELECT to_regclass(:nombre) IS NOT NULL")
                .param("nombre", "conciliacion." + tabla.particion(mes))
                .query(Boolean.class)
                .single()));
    }

    private void crear(Tabla tabla, LocalDate mes) {
        Instant limite = Instant.now().plus(REINTENTOS);
        for (int intento = 1; ; intento++) {
            try {
                transaccion.executeWithoutResult(estado -> {
                    // El turno se espera sin límite y sin nada bloqueado; el límite vale para lo que sigue
                    jdbc.sql("SELECT pg_advisory_xact_lock(:clase, :turno)")
                            .param("clase", CLASE_DEL_TURNO)
                            .param("turno", TURNO)
                            .query()
                            .singleRow();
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
