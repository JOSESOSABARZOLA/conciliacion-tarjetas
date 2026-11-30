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
