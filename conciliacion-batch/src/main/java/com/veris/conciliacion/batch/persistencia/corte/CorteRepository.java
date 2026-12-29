package com.veris.conciliacion.batch.persistencia.corte;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** {@code cortes}. Lo usa solo el servicio del corte (R-06). */
@Repository
public class CorteRepository {

    /** Un corte con sus fechas. */
    public record CorteFila(long id, LocalDate fechaDesde, LocalDate fechaHasta) {}

    private final JdbcClient jdbc;

    public CorteRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Crea el corte si no existe; el índice único de banco e inicio evita duplicarlo (ux_corte_inicio). */
    public void crearSiNoExiste(long bancoId, LocalDate desde, LocalDate hasta) {
        jdbc.sql("""
                        INSERT INTO cortes (banco_id, fecha_desde, fecha_hasta)
                        VALUES (:banco, :desde, :hasta)
                        ON CONFLICT (banco_id, fecha_desde) DO NOTHING
                        """)
                .param("banco", bancoId)
                .param("desde", desde)
                .param("hasta", hasta)
                .update();
    }

    /** Un corte con su banco y su estado. */
    public record CorteDeBanco(long id, long bancoId, LocalDate fechaDesde, LocalDate fechaHasta, String estado) {}

    public Optional<CorteDeBanco> porId(long id) {
        return jdbc.sql("SELECT id, banco_id, fecha_desde, fecha_hasta, estado FROM cortes WHERE id = :id")
                .param("id", id)
                .query((fila, n) -> new CorteDeBanco(
                        fila.getLong("id"),
                        fila.getLong("banco_id"),
                        fila.getObject("fecha_desde", LocalDate.class),
                        fila.getObject("fecha_hasta", LocalDate.class),
                        fila.getString("estado")))
                .optional();
    }

    /** El estado de cada corte, por su id. */
    public Map<Long, String> estados(Collection<Long> ids) {
        Map<Long, String> estados = new HashMap<>();
        jdbc.sql("SELECT id, estado FROM cortes WHERE id IN (:ids)")
                .param("ids", ids)
                .query(fila -> {
                    estados.put(fila.getLong("id"), fila.getString("estado"));
                });
        return estados;
    }

    /** Los cortes de un banco, del más reciente al más antiguo. */
    public List<CorteDeBanco> delBanco(long bancoId) {
        return jdbc.sql("""
                        SELECT id, banco_id, fecha_desde, fecha_hasta, estado FROM cortes
                        WHERE banco_id = :banco ORDER BY fecha_desde DESC
                        """)
                .param("banco", bancoId)
                .query((fila, n) -> new CorteDeBanco(
                        fila.getLong("id"),
                        fila.getLong("banco_id"),
                        fila.getObject("fecha_desde", LocalDate.class),
                        fila.getObject("fecha_hasta", LocalDate.class),
                        fila.getString("estado")))
                .list();
    }

    /**
     * Un corte con lo que decide si otro lo puede absorber (AP-369): su estado y si ya tiene alguna corrida, de cualquier
     * tipo y estado.
     */
    public record CorteConCorridas(
            long id, LocalDate fechaDesde, LocalDate fechaHasta, String estado, boolean conCorridas) {}

    /**
     * Ordena en una transacción los cambios de periodo de los cortes de un banco (AP-369): quien asigna un corte espera a
     * que termine quien lo está asignando, y ninguno ve un periodo a medias. Se libera al terminar la transacción.
     */
    public void bloquearBanco(long bancoId) {
        jdbc.sql("SELECT pg_advisory_xact_lock(:clase, CAST(:banco AS integer))")
                .param("clase", CLASE_DE_BLOQUEO)
                .param("banco", bancoId)
                .query()
                .singleRow();
    }

    /** El corte del banco cuyo periodo contiene ese día, si lo hay. */
    public Optional<CorteConCorridas> queContiene(long bancoId, LocalDate dia) {
        return jdbc.sql(CON_CORRIDAS + " WHERE c.banco_id = :banco AND c.fecha_desde <= :dia AND c.fecha_hasta >= :dia"
                        + " ORDER BY c.fecha_desde LIMIT 1")
                .param("banco", bancoId)
                .param("dia", dia)
                .query(CorteRepository::conCorridas)
                .optional();
    }

    public Optional<CorteConCorridas> conCorridas(long id) {
        return jdbc.sql(CON_CORRIDAS + " WHERE c.id = :id")
                .param("id", id)
                .query(CorteRepository::conCorridas)
                .optional();
    }

    /** Los cortes del banco, menos uno, cuyo periodo se cruza con ese, del más antiguo al más reciente. */
    public List<CorteConCorridas> queSeCruzan(long bancoId, LocalDate desde, LocalDate hasta, long menos) {
        return jdbc.sql(CON_CORRIDAS + " WHERE c.banco_id = :banco AND c.id <> :menos"
                        + " AND c.fecha_desde <= :hasta AND c.fecha_hasta >= :desde ORDER BY c.fecha_desde")
                .param("banco", bancoId)
                .param("menos", menos)
                .param("desde", desde)
                .param("hasta", hasta)
                .query(CorteRepository::conCorridas)
                .list();
    }

    /** Cambia el periodo de un corte (AP-369). */
    public void cambiarPeriodo(long id, LocalDate desde, LocalDate hasta) {
        jdbc.sql("""
                        UPDATE cortes SET fecha_desde = :desde, fecha_hasta = :hasta,
                          version_fila = version_fila + 1, updated_at = now()
                        WHERE id = :id
                        """)
                .param("id", id)
                .param("desde", desde)
                .param("hasta", hasta)
                .update();
    }

    /**
     * Borra un corte absorbido por otro (AP-369). Solo uno abierto y sin corridas: nada más apunta a él, y sus archivos
     * pasan al otro corte.
     */
    public int borrarAbsorbido(long id) {
        return jdbc.sql("""
                        DELETE FROM cortes c WHERE c.id = :id AND c.estado = 'ABIERTO'
                          AND NOT EXISTS (SELECT 1 FROM corridas r WHERE r.corte_id = c.id)
                        """).param("id", id).update();
    }

    private static final int CLASE_DE_BLOQUEO = 369;

    private static final String CON_CORRIDAS = "SELECT c.id, c.fecha_desde, c.fecha_hasta, c.estado,"
            + " EXISTS (SELECT 1 FROM corridas r WHERE r.corte_id = c.id) AS con_corridas FROM cortes c";

    private static CorteConCorridas conCorridas(ResultSet fila, int n) throws SQLException {
        return new CorteConCorridas(
                fila.getLong("id"),
                fila.getObject("fecha_desde", LocalDate.class),
                fila.getObject("fecha_hasta", LocalDate.class),
                fila.getString("estado"),
                fila.getBoolean("con_corridas"));
    }

    public Optional<CorteFila> porInicio(long bancoId, LocalDate desde) {
        return jdbc.sql(
                        "SELECT id, fecha_desde, fecha_hasta FROM cortes WHERE banco_id = :banco AND fecha_desde = :desde")
                .param("banco", bancoId)
                .param("desde", desde)
                .query((fila, n) -> new CorteFila(
                        fila.getLong("id"),
                        fila.getObject("fecha_desde", LocalDate.class),
                        fila.getObject("fecha_hasta", LocalDate.class)))
                .optional();
    }
}
