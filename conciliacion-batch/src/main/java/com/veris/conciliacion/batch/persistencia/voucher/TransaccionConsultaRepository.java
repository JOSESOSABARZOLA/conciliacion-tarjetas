package com.veris.conciliacion.batch.persistencia.voucher;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Las transacciones de un corte para el panel (SCR-006, OPA-022 y OPA-023), con filtros y páginas. Solo lee; lo usa el
 * servicio de consulta del voucher. Los filtros entran como parámetros y el orden, de una lista cerrada: nunca texto
 * del usuario en el SQL.
 */
@Repository
public class TransaccionConsultaRepository {

    /** La marca que se muestra: la reclasificada, si la hay. */
    private static final String MARCA = "coalesce(marca_reclasificada, marca)";

    /**
     * Los filtros de la lista; un nulo o un conjunto vacío es «sin filtro».
     *
     * @param texto lo que se busca en el voucher, el lote o la autorización, sin distinguir mayúsculas
     */
    public record Filtros(long corteId, Set<String> estados, String marca, String texto) {}

    /** Los órdenes que admite la lista; los vacíos, al final. */
    public enum Orden {
        VOUCHER_ASC("voucher ASC NULLS LAST, id ASC"),
        VOUCHER_DESC("voucher DESC NULLS LAST, id DESC"),
        LOTE_ASC("lote ASC NULLS LAST, id ASC"),
        LOTE_DESC("lote DESC NULLS LAST, id DESC"),
        LIQUIDACION_ASC("numero_liquidacion ASC NULLS LAST, id ASC"),
        LIQUIDACION_DESC("numero_liquidacion DESC NULLS LAST, id DESC"),
        VALOR_ASC("valor_bruto ASC, id ASC"),
        VALOR_DESC("valor_bruto DESC, id DESC"),
        ESTADO_ASC("estado ASC, id ASC"),
        ESTADO_DESC("estado DESC, id DESC");

        private final String sql;

        Orden(String sql) {
            this.sql = sql;
        }
    }

    /** Una transacción, tal como está en la tabla; los textos son nulos si el archivo no los trae. */
    public record FilaDeTransaccion(
            long id,
            String numeroLiquidacion,
            String voucher,
            String lote,
            String autorizacion,
            String marca,
            BigDecimal valorBruto,
            String estado,
            LocalDate fecha) {}

    private static final String COLUMNAS = "id, numero_liquidacion, voucher, lote, autorizacion, " + MARCA
            + " AS marca_vista, valor_bruto, estado," + " fecha_transaccion";

    private final NamedParameterJdbcTemplate jdbc;

    public TransaccionConsultaRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long contar(Filtros filtros) {
        MapSqlParameterSource parametros = new MapSqlParameterSource();
        Long total = jdbc.queryForObject(
                "SELECT count(*) FROM transacciones_canonicas" + donde(filtros, parametros), parametros, Long.class);
        return total == null ? 0 : total;
    }

    public List<FilaDeTransaccion> pagina(Filtros filtros, Orden orden, long desde, int cuantos) {
        MapSqlParameterSource parametros =
                new MapSqlParameterSource().addValue("desde", desde).addValue("cuantos", cuantos);
        return jdbc.query(
                "SELECT " + COLUMNAS + " FROM transacciones_canonicas" + donde(filtros, parametros) + " ORDER BY "
                        + orden.sql + " OFFSET :desde LIMIT :cuantos",
                parametros,
                (fila, n) -> fila(fila));
    }

    /** Todas las que cumplen los filtros, para exportarlas. */
    public List<FilaDeTransaccion> todas(Filtros filtros, Orden orden) {
        MapSqlParameterSource parametros = new MapSqlParameterSource();
        return jdbc.query(
                "SELECT " + COLUMNAS + " FROM transacciones_canonicas" + donde(filtros, parametros) + " ORDER BY "
                        + orden.sql,
                parametros,
                (fila, n) -> fila(fila));
    }

    /** La fecha del vale más antiguo y la del más reciente de un grupo de vales, tal como están guardadas. */
    public record FechasDeVales(LocalDate desde, LocalDate hasta) {}

    /** Por corte, las fechas de su vale más antiguo y más reciente, sin los anulados; un corte sin vales no aparece. */
    public Map<Long, FechasDeVales> fechasPorCorte(Collection<Long> cortes) {
        return fechas("corte_id", cortes);
    }

    /** Por liquidación, como {@link #fechasPorCorte}. */
    public Map<Long, FechasDeVales> fechasPorLiquidacion(Collection<Long> liquidaciones) {
        return fechas("liquidacion_id", liquidaciones);
    }

    /** El mínimo y el máximo de la fecha que trae cada vale: no se calcula ninguna fecha nueva (AP-442). */
    private Map<Long, FechasDeVales> fechas(String columna, Collection<Long> ids) {
        Map<Long, FechasDeVales> fechas = new HashMap<>();
        if (ids.isEmpty()) {
            return fechas;
        }
        // La columna es una de las dos constantes de arriba, nunca texto de quien consulta
        jdbc.query(
                "SELECT " + columna + " AS grupo, min(fecha_transaccion) AS desde, max(fecha_transaccion) AS hasta"
                        + " FROM transacciones_canonicas WHERE " + columna + " IN (:ids) AND estado <> 'ANULADA'"
                        + " GROUP BY " + columna,
                new MapSqlParameterSource("ids", ids),
                (RowCallbackHandler) fila -> fechas.put(
                        fila.getLong("grupo"),
                        new FechasDeVales(
                                fila.getObject("desde", LocalDate.class), fila.getObject("hasta", LocalDate.class))));
        return fechas;
    }

    private static String donde(Filtros filtros, MapSqlParameterSource parametros) {
        List<String> condiciones = new ArrayList<>(List.of("corte_id = :corte"));
        parametros.addValue("corte", filtros.corteId());
        if (filtros.estados() != null && !filtros.estados().isEmpty()) {
            condiciones.add("estado IN (:estados)");
            parametros.addValue("estados", filtros.estados());
        }
        if (filtros.marca() != null) {
            condiciones.add(MARCA + " = :marca");
            parametros.addValue("marca", filtros.marca());
        }
        if (filtros.texto() != null) {
            condiciones.add("(voucher ILIKE :texto OR lote ILIKE :texto OR autorizacion ILIKE :texto)");
            parametros.addValue("texto", "%" + literal(filtros.texto()) + "%");
        }
        return " WHERE " + String.join(" AND ", condiciones);
    }

    /** El texto buscado se busca tal cual: sus comodines de LIKE se escapan. */
    static String literal(String texto) {
        return texto.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static FilaDeTransaccion fila(ResultSet fila) throws SQLException {
        return new FilaDeTransaccion(
                fila.getLong("id"),
                fila.getString("numero_liquidacion"),
                fila.getString("voucher"),
                fila.getString("lote"),
                fila.getString("autorizacion"),
                fila.getString("marca_vista"),
                fila.getBigDecimal("valor_bruto"),
                fila.getString("estado"),
                fila.getObject("fecha_transaccion", LocalDate.class));
    }
}
