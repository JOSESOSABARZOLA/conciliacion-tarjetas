package com.veris.conciliacion.batch.persistencia.historico;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * {@code v_historico_corridas}: corridas, archivos, descargas automáticas, exportaciones y exportables en una sola lista
 * (SCR-016; V006, AP-231). Solo lee.
 */
@Repository
public class HistoricoRepository {

    /** Un elemento tal como lo da la vista. */
    public record ElementoFila(
            String tipo,
            long id,
            Long bancoId,
            Long corteId,
            OffsetDateTime ocurridoAt,
            String estado,
            String resumen) {}

    /** Los filtros de la búsqueda; uno nulo no filtra. Las fechas son de Ecuador. */
    public record Filtros(Long bancoId, LocalDate desde, LocalDate hasta, String tipo, String estado, String texto) {}

    private static final String FECHA = "CAST(ocurrido_at AT TIME ZONE 'America/Guayaquil' AS date)";

    private final NamedParameterJdbcTemplate jdbc;

    public HistoricoRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long contar(Filtros filtros) {
        MapSqlParameterSource parametros = new MapSqlParameterSource();
        Long total = jdbc.queryForObject(
                "SELECT count(*) FROM v_historico_corridas" + donde(filtros, parametros), parametros, Long.class);
        return total == null ? 0 : total;
    }

    /** Por fecha del evento, y por tipo e id para que el orden sea estable. */
    public List<ElementoFila> pagina(Filtros filtros, boolean ascendente, long desde, int cuantos) {
        MapSqlParameterSource parametros =
                new MapSqlParameterSource().addValue("desde_fila", desde).addValue("cuantos", cuantos);
        String sentido = ascendente ? "ASC" : "DESC";
        return jdbc.query(
                "SELECT tipo_evento, registro_id, banco_id, corte_id, ocurrido_at, estado, detalle"
                        + " FROM v_historico_corridas" + donde(filtros, parametros)
                        + " ORDER BY ocurrido_at " + sentido + " NULLS LAST, tipo_evento, registro_id " + sentido
                        + " OFFSET :desde_fila LIMIT :cuantos",
                parametros,
                (fila, n) -> elemento(fila));
    }

    private static String donde(Filtros filtros, MapSqlParameterSource parametros) {
        List<String> condiciones = new ArrayList<>();
        if (filtros.bancoId() != null) {
            condiciones.add("banco_id = :banco");
            parametros.addValue("banco", filtros.bancoId());
        }
        if (filtros.desde() != null) {
            condiciones.add(FECHA + " >= :desde");
            parametros.addValue("desde", filtros.desde());
        }
        if (filtros.hasta() != null) {
            condiciones.add(FECHA + " <= :hasta");
            parametros.addValue("hasta", filtros.hasta());
        }
        if (filtros.tipo() != null) {
            condiciones.add("tipo_evento = :tipo");
            parametros.addValue("tipo", filtros.tipo());
        }
        if (filtros.estado() != null) {
            condiciones.add("estado = :estado");
            parametros.addValue("estado", filtros.estado());
        }
        if (filtros.texto() != null) {
            condiciones.add("detalle ILIKE :texto ESCAPE '\\'");
            parametros.addValue("texto", "%" + escapar(filtros.texto()) + "%");
        }
        return condiciones.isEmpty() ? "" : " WHERE " + String.join(" AND ", condiciones);
    }

    /** El texto se busca tal cual: sus comodines de LIKE no lo son. */
    private static String escapar(String texto) {
        return texto.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static ElementoFila elemento(ResultSet fila) throws SQLException {
        return new ElementoFila(
                fila.getString("tipo_evento"),
                fila.getLong("registro_id"),
                fila.getObject("banco_id", Long.class),
                fila.getObject("corte_id", Long.class),
                fila.getObject("ocurrido_at", OffsetDateTime.class),
                fila.getString("estado"),
                fila.getString("detalle"));
    }
}
