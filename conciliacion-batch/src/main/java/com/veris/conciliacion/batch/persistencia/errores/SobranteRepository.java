package com.veris.conciliacion.batch.persistencia.errores;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * {@code sobrantes}, con JDBC. Lo usa solo el componente de excepciones, dueño también de los errores (CMP-EXC). Los
 * filtros entran como parámetros y el orden, de una lista cerrada: nunca texto del usuario en el SQL. El corte de un
 * sobrante es el de su error de origen.
 */
@Repository
public class SobranteRepository {

    /** La fecha de un sobrante es la de su registro, en la hora de Ecuador. */
    private static final String FECHA = "CAST(s.created_at AT TIME ZONE 'America/Guayaquil' AS date)";

    private static final String COLUMNAS = "s.id, s.transaccion_id, s.error_id, s.banco_liquidador_id,"
            + " s.texto_transaccion, s.valor, s.estado, " + FECHA + " AS fecha, e.corte_id";

    /** Un sobrante que declara una persona desde la bandeja (AP-225). */
    public record SobranteNuevo(
            long transaccionId, long errorId, long bancoLiquidadorId, String textoTransaccion, BigDecimal valor) {}

    /** Un sobrante, como está en la tabla, con el corte de su error. */
    public record SobranteFila(
            long id,
            long transaccionId,
            Long errorId,
            long bancoLiquidadorId,
            String textoTransaccion,
            BigDecimal valor,
            String estado,
            LocalDate fecha,
            Long corteId) {}

    /** Los filtros de la lista; un nulo es «sin filtro». */
    public record Filtros(Long bancoId, Long corteId, String estado, String texto, LocalDate desde, LocalDate hasta) {}

    /** Los órdenes que admite la lista. */
    public enum Orden {
        FECHA_DESC("fecha DESC, s.id DESC"),
        FECHA_ASC("fecha ASC, s.id ASC"),
        VALOR_DESC("s.valor DESC, s.id DESC"),
        VALOR_ASC("s.valor ASC, s.id ASC");

        private final String sql;

        Orden(String sql) {
            this.sql = sql;
        }
    }

    private final NamedParameterJdbcTemplate jdbc;

    public SobranteRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** @return el id del sobrante, registrado */
    public long insertar(SobranteNuevo sobrante) {
        Long id = jdbc.queryForObject(
                """
                INSERT INTO sobrantes (transaccion_id, origen, error_id, banco_liquidador_id, texto_transaccion, valor,
                                       estado)
                VALUES (:transaccion, 'PERSONA', :error, :banco, :texto, :valor, 'REGISTRADO')
                RETURNING id
                """,
                new MapSqlParameterSource("transaccion", sobrante.transaccionId())
                        .addValue("error", sobrante.errorId())
                        .addValue("banco", sobrante.bancoLiquidadorId())
                        .addValue("texto", sobrante.textoTransaccion())
                        .addValue("valor", sobrante.valor()),
                Long.class);
        return id == null ? 0 : id;
    }

    public Optional<SobranteFila> porId(long id) {
        return jdbc
                .query(
                        "SELECT " + COLUMNAS + " FROM sobrantes s LEFT JOIN errores_conciliacion e ON e.id = s.error_id"
                                + " WHERE s.id = :id",
                        new MapSqlParameterSource("id", id),
                        (fila, n) -> fila(fila))
                .stream()
                .findFirst();
    }

    /** @return si pasó de registrado a anulado; un sobrante ya exportado no se devuelve */
    public boolean anular(long id) {
        return jdbc.update(
                        "UPDATE sobrantes SET estado = 'ANULADO' WHERE id = :id AND estado = 'REGISTRADO'",
                        new MapSqlParameterSource("id", id))
                == 1;
    }

    public long contar(Filtros filtros) {
        MapSqlParameterSource parametros = new MapSqlParameterSource();
        Long total = jdbc.queryForObject(
                "SELECT count(*) FROM sobrantes s LEFT JOIN errores_conciliacion e ON e.id = s.error_id"
                        + donde(filtros, parametros),
                parametros,
                Long.class);
        return total == null ? 0 : total;
    }

    public List<SobranteFila> pagina(Filtros filtros, Orden orden, long desde, int cuantos) {
        MapSqlParameterSource parametros =
                new MapSqlParameterSource().addValue("desde", desde).addValue("cuantos", cuantos);
        return jdbc.query(
                "SELECT " + COLUMNAS + " FROM sobrantes s LEFT JOIN errores_conciliacion e ON e.id = s.error_id"
                        + donde(filtros, parametros) + " ORDER BY " + orden.sql + " OFFSET :desde LIMIT :cuantos",
                parametros,
                (fila, n) -> fila(fila));
    }

    private static String donde(Filtros filtros, MapSqlParameterSource parametros) {
        List<String> condiciones = new ArrayList<>();
        condicion(condiciones, parametros, "s.banco_liquidador_id = :banco", "banco", filtros.bancoId());
        condicion(condiciones, parametros, "e.corte_id = :corte", "corte", filtros.corteId());
        condicion(condiciones, parametros, "s.estado = :estado", "estado", filtros.estado());
        condicion(condiciones, parametros, FECHA + " >= :desdeFecha", "desdeFecha", filtros.desde());
        condicion(condiciones, parametros, FECHA + " <= :hastaFecha", "hastaFecha", filtros.hasta());
        if (filtros.texto() != null) {
            condiciones.add("s.texto_transaccion ILIKE :texto");
            parametros.addValue("texto", "%" + literal(filtros.texto()) + "%");
        }
        return condiciones.isEmpty() ? "" : " WHERE " + String.join(" AND ", condiciones);
    }

    private static void condicion(
            List<String> condiciones, MapSqlParameterSource parametros, String sql, String nombre, Object valor) {
        if (valor != null) {
            condiciones.add(sql);
            parametros.addValue(nombre, valor);
        }
    }

    /** El texto buscado se busca tal cual: sus comodines de LIKE se escapan. */
    private static String literal(String texto) {
        return texto.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static SobranteFila fila(ResultSet fila) throws SQLException {
        return new SobranteFila(
                fila.getLong("id"),
                fila.getLong("transaccion_id"),
                fila.getObject("error_id", Long.class),
                fila.getLong("banco_liquidador_id"),
                fila.getString("texto_transaccion"),
                fila.getBigDecimal("valor"),
                fila.getString("estado"),
                fila.getObject("fecha", LocalDate.class),
                fila.getObject("corte_id", Long.class));
    }
}
