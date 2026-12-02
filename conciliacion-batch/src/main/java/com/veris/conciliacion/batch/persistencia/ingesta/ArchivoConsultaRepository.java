package com.veris.conciliacion.batch.persistencia.ingesta;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * La lista de {@code archivos_ingestados} del panel (SCR-003), con filtros y páginas. Solo lee; lo usa el servicio de
 * consulta de la ingesta. Los filtros entran como parámetros y el orden, de una lista cerrada: nunca texto del usuario
 * en el SQL.
 */
@Repository
public class ArchivoConsultaRepository {

    /** Los filtros de la lista; un nulo es «sin filtro». Las fechas ya vienen como instantes, en el huso de Ecuador. */
    public record Filtros(
            Long bancoId,
            String tipo,
            String origen,
            String estado,
            OffsetDateTime recibidoDesde,
            OffsetDateTime recibidoAntesDe) {}

    /** Los órdenes que admite la lista. */
    public enum Orden {
        RECIBIDO_DESC("recibido_at DESC, id DESC"),
        RECIBIDO_ASC("recibido_at ASC, id ASC"),
        NOMBRE_ASC("nombre_original ASC, id ASC"),
        NOMBRE_DESC("nombre_original DESC, id DESC"),
        ESTADO_ASC("estado ASC, id ASC"),
        ESTADO_DESC("estado DESC, id DESC");

        private final String sql;

        Orden(String sql) {
            this.sql = sql;
        }
    }

    /** Una fila de la lista, tal como está en la tabla. */
    public record FilaDeArchivo(
            long id,
            Long bancoId,
            Long bankPackId,
            String tipo,
            String origen,
            Long descargaRpaId,
            String nombreOriginal,
            String hashSha256,
            long tamanoBytes,
            Long archivoPadreId,
            String estado,
            String errorDetalle,
            Integer totalRegistros,
            BigDecimal totalMonto,
            OffsetDateTime recibidoAt,
            OffsetDateTime procesadoAt,
            long createdBy) {}

    private static final String COLUMNAS = "id, banco_id, bank_pack_id, tipo, origen, descarga_rpa_id, nombre_original,"
            + " hash_sha256, tamano_bytes, archivo_padre_id, estado, error_detalle, total_registros, total_monto,"
            + " recibido_at, procesado_at, created_by";

    private final NamedParameterJdbcTemplate jdbc;

    public ArchivoConsultaRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long contar(Filtros filtros) {
        MapSqlParameterSource parametros = new MapSqlParameterSource();
        String donde = donde(filtros, parametros);
        Long total = jdbc.queryForObject("SELECT count(*) FROM archivos_ingestados" + donde, parametros, Long.class);
        return total == null ? 0 : total;
    }

    public List<FilaDeArchivo> pagina(Filtros filtros, Orden orden, long desde, int cuantos) {
        MapSqlParameterSource parametros =
                new MapSqlParameterSource().addValue("desde", desde).addValue("cuantos", cuantos);
        String donde = donde(filtros, parametros);
        return jdbc.query(
                "SELECT " + COLUMNAS + " FROM archivos_ingestados" + donde + " ORDER BY " + orden.sql
                        + " OFFSET :desde LIMIT :cuantos",
                parametros,
                (fila, n) -> fila(fila));
    }

    public Optional<FilaDeArchivo> porId(long id) {
        return jdbc
                .query(
                        "SELECT " + COLUMNAS + " FROM archivos_ingestados WHERE id = :id",
                        new MapSqlParameterSource("id", id),
                        (fila, n) -> fila(fila))
                .stream()
                .findFirst();
    }

    private static String donde(Filtros filtros, MapSqlParameterSource parametros) {
        List<String> condiciones = new ArrayList<>();
        condicion(condiciones, parametros, "banco_id = :banco", "banco", filtros.bancoId());
        condicion(condiciones, parametros, "tipo = :tipo", "tipo", filtros.tipo());
        condicion(condiciones, parametros, "origen = :origen", "origen", filtros.origen());
        condicion(condiciones, parametros, "estado = :estado", "estado", filtros.estado());
        condicion(condiciones, parametros, "recibido_at >= :recibidoDesde", "recibidoDesde", filtros.recibidoDesde());
        condicion(
                condiciones,
                parametros,
                "recibido_at < :recibidoAntesDe",
                "recibidoAntesDe",
                filtros.recibidoAntesDe());
        return condiciones.isEmpty() ? "" : " WHERE " + String.join(" AND ", condiciones);
    }

    private static void condicion(
            List<String> condiciones, MapSqlParameterSource parametros, String sql, String nombre, Object valor) {
        if (valor != null) {
            condiciones.add(sql);
            parametros.addValue(nombre, valor);
        }
    }

    private static FilaDeArchivo fila(java.sql.ResultSet fila) throws java.sql.SQLException {
        return new FilaDeArchivo(
                fila.getLong("id"),
                fila.getObject("banco_id", Long.class),
                fila.getObject("bank_pack_id", Long.class),
                fila.getString("tipo"),
                fila.getString("origen"),
                fila.getObject("descarga_rpa_id", Long.class),
                fila.getString("nombre_original"),
                fila.getString("hash_sha256"),
                fila.getLong("tamano_bytes"),
                fila.getObject("archivo_padre_id", Long.class),
                fila.getString("estado"),
                fila.getString("error_detalle"),
                fila.getObject("total_registros", Integer.class),
                fila.getBigDecimal("total_monto"),
                fila.getObject("recibido_at", OffsetDateTime.class),
                fila.getObject("procesado_at", OffsetDateTime.class),
                fila.getLong("created_by"));
    }
}
