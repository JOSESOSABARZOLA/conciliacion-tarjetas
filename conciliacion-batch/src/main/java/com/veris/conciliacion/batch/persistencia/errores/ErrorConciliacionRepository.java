package com.veris.conciliacion.batch.persistencia.errores;

import java.util.List;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Repository;

/** {@code errores_conciliacion}, con JDBC y por lotes (DEC-031). Lo usa solo el servicio de errores (R-06). */
@Repository
public class ErrorConciliacionRepository {

    /**
     * Un error que registra la corrida.
     *
     * @param liquidacionId la liquidación del vale ({@code ciclo_id})
     * @param candidatos las cuentas por cobrar candidatas, en JSON, o vacío
     */
    public record ErrorNuevo(
            long transaccionId,
            long corridaId,
            Long liquidacionId,
            long corteId,
            String motivo,
            String detalle,
            String candidatos) {}

    /** Un vale con un error abierto no recibe otro ({@code ux_err_tx_abierto}): repetir el paso no duplica nada. */
    private static final String INSERTAR = """
            INSERT INTO errores_conciliacion (transaccion_id, origen, corrida_id, ciclo_id, corte_id, motivo, detalle,
                                              candidatos, estado)
            VALUES (:transaccion, 'CORRIDA', :corrida, :liquidacion, :corte, :motivo, :detalle,
                    CAST(:candidatos AS jsonb), 'ABIERTO')
            ON CONFLICT (transaccion_id) WHERE estado NOT IN ('RESUELTO_MATCH','RESUELTO_SOBRANTE','DESCARTADO')
            DO NOTHING
            """;

    private final NamedParameterJdbcTemplate plantilla;

    public ErrorConciliacionRepository(NamedParameterJdbcTemplate plantilla) {
        this.plantilla = plantilla;
    }

    private static final String CERRADOS = "('RESUELTO_MATCH','RESUELTO_SOBRANTE','DESCARTADO')";
    private static final String FILTROS = " WHERE corte_id = :corte"
            + " AND (CAST(:motivo AS text) IS NULL OR motivo = CAST(:motivo AS text))"
            + " AND (CAST(:estado AS text) IS NULL OR estado = CAST(:estado AS text))";

    /** Cuántos errores de un corte siguen pendientes y cuántos se resolvieron o descartaron. */
    public record Recuentos(long pendientes, long resueltos) {}

    public Recuentos recuentos(long corteId) {
        return plantilla.queryForObject(
                "SELECT count(*) FILTER (WHERE estado NOT IN " + CERRADOS + ") AS pendientes,"
                        + " count(*) FILTER (WHERE estado IN " + CERRADOS + ") AS resueltos"
                        + " FROM errores_conciliacion WHERE corte_id = :corte",
                new MapSqlParameterSource("corte", corteId),
                (fila, n) -> new Recuentos(fila.getLong("pendientes"), fila.getLong("resueltos")));
    }

    /** Un error pendiente: su motivo y su voucher. */
    public record Pendiente(String motivo, long transaccionId) {}

    public List<Pendiente> pendientes(long corteId) {
        return plantilla.query(
                "SELECT motivo, transaccion_id FROM errores_conciliacion WHERE corte_id = :corte"
                        + " AND estado NOT IN " + CERRADOS + " ORDER BY id",
                new MapSqlParameterSource("corte", corteId),
                (fila, n) -> new Pendiente(fila.getString("motivo"), fila.getLong("transaccion_id")));
    }

    /** Un error con lo que se muestra en la bandeja. */
    public record ErrorFila(
            long id, long transaccionId, String motivo, String detalle, String candidatos, String estado) {}

    /** Una página de los errores de un corte, opcionalmente de un motivo y un estado, en orden de id. */
    public List<ErrorFila> pagina(long corteId, String motivo, String estado, int desde, int cuantos) {
        return plantilla.query(
                "SELECT id, transaccion_id, motivo, detalle, CAST(candidatos AS text) AS candidatos, estado"
                        + " FROM errores_conciliacion" + FILTROS + " ORDER BY id LIMIT :cuantos OFFSET :desde",
                filtros(corteId, motivo, estado).addValue("cuantos", cuantos).addValue("desde", desde),
                (fila, n) -> new ErrorFila(
                        fila.getLong("id"),
                        fila.getLong("transaccion_id"),
                        fila.getString("motivo"),
                        fila.getString("detalle"),
                        fila.getString("candidatos"),
                        fila.getString("estado")));
    }

    public long contar(long corteId, String motivo, String estado) {
        return plantilla.queryForObject(
                "SELECT count(*) FROM errores_conciliacion" + FILTROS, filtros(corteId, motivo, estado), Long.class);
    }

    private static MapSqlParameterSource filtros(long corteId, String motivo, String estado) {
        return new MapSqlParameterSource("corte", corteId)
                .addValue("motivo", motivo)
                .addValue("estado", estado);
    }

    /** Cuántos errores siguen abiertos en un corte: ni resueltos ni descartados. */
    public long abiertosDelCorte(long corteId) {
        return plantilla.queryForObject(
                "SELECT count(*) FROM errores_conciliacion WHERE corte_id = :corte"
                        + " AND estado NOT IN ('RESUELTO_MATCH','RESUELTO_SOBRANTE','DESCARTADO')",
                new MapSqlParameterSource("corte", corteId),
                Long.class);
    }

    public void insertar(List<ErrorNuevo> errores) {
        SqlParameterSource[] lote = errores.stream()
                .map(error -> new MapSqlParameterSource()
                        .addValue("transaccion", error.transaccionId())
                        .addValue("corrida", error.corridaId())
                        .addValue("liquidacion", error.liquidacionId())
                        .addValue("corte", error.corteId())
                        .addValue("motivo", error.motivo())
                        .addValue("detalle", error.detalle())
                        .addValue("candidatos", error.candidatos()))
                .toArray(SqlParameterSource[]::new);
        plantilla.batchUpdate(INSERTAR, lote);
    }
}
