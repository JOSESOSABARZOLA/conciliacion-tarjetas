package com.veris.conciliacion.batch.persistencia.exportacion;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@code exportables_excel}: el registro de cada Excel del periodo, de solo inserción (CMP-XLS; HU-052). */
@Repository
public class ExportableRepository {

    /** Un exportable generado. */
    public record ExportableNuevo(
            Long corridaId,
            long bancoId,
            String periodo,
            String tipo,
            String ruta,
            String hash,
            int totalFilas,
            long creadoPor) {}

    /** Un exportable del historial. */
    public record ExportableFila(
            long id,
            String tipo,
            Long bancoId,
            String periodo,
            Long corridaId,
            int totalFilas,
            String hash,
            OffsetDateTime generadoAt,
            long generadoPor) {}

    private final NamedParameterJdbcTemplate jdbc;

    public ExportableRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long insertar(ExportableNuevo exportable) {
        Long id = jdbc.queryForObject(
                """
                INSERT INTO exportables_excel (corrida_id, banco_id, periodo, tipo, ruta_archivo, hash_sha256,
                                               total_filas, created_by)
                VALUES (:corrida, :banco, :periodo, :tipo, :ruta, :hash, :filas, :usuario)
                RETURNING id
                """,
                new MapSqlParameterSource("corrida", exportable.corridaId())
                        .addValue("banco", exportable.bancoId())
                        .addValue("periodo", exportable.periodo())
                        .addValue("tipo", exportable.tipo())
                        .addValue("ruta", exportable.ruta())
                        .addValue("hash", exportable.hash())
                        .addValue("filas", exportable.totalFilas())
                        .addValue("usuario", exportable.creadoPor()),
                Long.class);
        return id == null ? 0 : id;
    }

    public long contar(Long bancoId, String periodo, String tipo) {
        MapSqlParameterSource parametros = new MapSqlParameterSource();
        Long total = jdbc.queryForObject(
                "SELECT count(*) FROM exportables_excel" + donde(bancoId, periodo, tipo, parametros),
                parametros,
                Long.class);
        return total == null ? 0 : total;
    }

    /** El historial, del más reciente al más antiguo. */
    public List<ExportableFila> pagina(Long bancoId, String periodo, String tipo, long desde, int cuantos) {
        MapSqlParameterSource parametros =
                new MapSqlParameterSource().addValue("desde", desde).addValue("cuantos", cuantos);
        return jdbc.query(
                "SELECT id, tipo, banco_id, periodo, corrida_id, total_filas, hash_sha256, created_at, created_by"
                        + " FROM exportables_excel" + donde(bancoId, periodo, tipo, parametros)
                        + " ORDER BY created_at DESC, id DESC OFFSET :desde LIMIT :cuantos",
                parametros,
                (fila, n) -> new ExportableFila(
                        fila.getLong("id"),
                        fila.getString("tipo"),
                        fila.getObject("banco_id", Long.class),
                        fila.getString("periodo"),
                        fila.getObject("corrida_id", Long.class),
                        fila.getInt("total_filas"),
                        fila.getString("hash_sha256"),
                        fila.getObject("created_at", OffsetDateTime.class),
                        fila.getLong("created_by")));
    }

    /** Dónde está guardado un exportable y su huella, para descargarlo tal cual. */
    public record ExportableGuardado(long id, String tipo, String ruta, String hash, Long corridaId, String periodo) {}

    public Optional<ExportableGuardado> guardado(long id) {
        return jdbc
                .query(
                        "SELECT id, tipo, ruta_archivo, hash_sha256, corrida_id, periodo FROM exportables_excel"
                                + " WHERE id = :id",
                        new MapSqlParameterSource("id", id),
                        (fila, n) -> new ExportableGuardado(
                                fila.getLong("id"),
                                fila.getString("tipo"),
                                fila.getString("ruta_archivo"),
                                fila.getString("hash_sha256"),
                                fila.getObject("corrida_id", Long.class),
                                fila.getString("periodo")))
                .stream()
                .findFirst();
    }

    private static String donde(Long bancoId, String periodo, String tipo, MapSqlParameterSource parametros) {
        List<String> condiciones = new ArrayList<>();
        if (bancoId != null) {
            condiciones.add("banco_id = :banco");
            parametros.addValue("banco", bancoId);
        }
        if (periodo != null) {
            condiciones.add("periodo = :periodo");
            parametros.addValue("periodo", periodo);
        }
        if (tipo != null) {
            condiciones.add("tipo = :tipo");
            parametros.addValue("tipo", tipo);
        }
        return condiciones.isEmpty() ? "" : " WHERE " + String.join(" AND ", condiciones);
    }
}
