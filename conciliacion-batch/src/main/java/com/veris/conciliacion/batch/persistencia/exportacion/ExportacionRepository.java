package com.veris.conciliacion.batch.persistencia.exportacion;

import com.veris.conciliacion.batch.persistencia.compartido.ListaDeIds;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * {@code exportaciones_erp} y {@code exportacion_detalle}, con JDBC (DEC-031). Lo usa solo el servicio de la
 * exportación (R-06).
 */
@Repository
public class ExportacionRepository {

    /** Cuántos vales se consultan a la vez, lejos del límite de parámetros de PostgreSQL. */
    private static final int BLOQUE_DE_CONSULTA = 1000;

    /** Un archivo al ERP recién generado. */
    public record ExportacionNueva(
            UUID grupo,
            long bancoId,
            long corteId,
            String plantilla,
            LocalDate fechaContable,
            String ruta,
            String hash,
            int totalLineas,
            BigDecimal totalValor,
            long bankPackId,
            long creadaPor) {}

    /** Una línea del archivo: el voucher que lleva y su contenido por columna, en JSON. */
    public record LineaNueva(long transaccionId, int nroLinea, String contenido) {}

    /** Un archivo al ERP guardado. */
    public record ExportacionFila(
            long id,
            UUID grupo,
            long corteId,
            String plantilla,
            LocalDate fechaContable,
            String ruta,
            String hash,
            int totalLineas,
            BigDecimal totalValor,
            String estado) {}

    private static final String INSERTAR_DETALLE = """
            INSERT INTO exportacion_detalle (exportacion_id, transaccion_id, nro_linea, contenido)
            VALUES (:exportacion, :transaccion, :linea, CAST(:contenido AS jsonb))
            """;

    private final NamedParameterJdbcTemplate plantilla;
    private final JdbcClient jdbc;

    public ExportacionRepository(NamedParameterJdbcTemplate plantilla, JdbcClient jdbc) {
        this.plantilla = plantilla;
        this.jdbc = jdbc;
    }

    public long crear(ExportacionNueva exportacion) {
        return jdbc.sql("""
                        INSERT INTO exportaciones_erp (grupo_export, banco_id, corte_id, plantilla, fecha_contable,
                                                       ruta_archivo, hash_sha256, total_lineas, total_valor, estado,
                                                       bank_pack_id, created_by)
                        VALUES (:grupo, :banco, :corte, :plantilla, :fecha, :ruta, :hash, :lineas, :valor, 'GENERADA',
                                :pack, :usuario)
                        RETURNING id
                        """)
                .param("grupo", exportacion.grupo())
                .param("banco", exportacion.bancoId())
                .param("corte", exportacion.corteId())
                .param("plantilla", exportacion.plantilla())
                .param("fecha", exportacion.fechaContable())
                .param("ruta", exportacion.ruta())
                .param("hash", exportacion.hash())
                .param("lineas", exportacion.totalLineas())
                .param("valor", exportacion.totalValor())
                .param("pack", exportacion.bankPackId())
                .param("usuario", exportacion.creadaPor())
                .query(Long.class)
                .single();
    }

    /**
     * Las líneas del archivo. Un voucher ya exportado y no anulado no entra otra vez ({@code ux_expdet_tx}; VF-36).
     *
     * @throws org.springframework.dao.DuplicateKeyException si alguno ya estaba exportado
     */
    public void insertarDetalle(long exportacionId, List<LineaNueva> lineas) {
        SqlParameterSource[] lote = lineas.stream()
                .map(linea -> new MapSqlParameterSource()
                        .addValue("exportacion", exportacionId)
                        .addValue("transaccion", linea.transaccionId())
                        .addValue("linea", linea.nroLinea())
                        .addValue("contenido", linea.contenido()))
                .toArray(SqlParameterSource[]::new);
        plantilla.batchUpdate(INSERTAR_DETALLE, lote);
    }

    public Optional<ExportacionFila> porId(long id) {
        return jdbc.sql("""
                        SELECT id, grupo_export, corte_id, plantilla, fecha_contable, ruta_archivo, hash_sha256,
                               total_lineas, total_valor, estado
                        FROM exportaciones_erp WHERE id = :id
                        """)
                .param("id", id)
                .query((fila, n) -> new ExportacionFila(
                        fila.getLong("id"),
                        fila.getObject("grupo_export", UUID.class),
                        fila.getLong("corte_id"),
                        fila.getString("plantilla"),
                        fila.getObject("fecha_contable", LocalDate.class),
                        fila.getString("ruta_archivo"),
                        fila.getString("hash_sha256"),
                        fila.getInt("total_lineas"),
                        fila.getBigDecimal("total_valor"),
                        fila.getString("estado")))
                .optional();
    }

    /**
     * El número de documento del ERP de cada vale que entró en una exportación contabilizada y no anulada; los demás no
     * aparecen (SCR-013).
     */
    public Map<Long, String> documentosDe(Collection<Long> transacciones) {
        Map<Long, String> documentos = new HashMap<>();
        if (transacciones.isEmpty()) {
            return documentos;
        }
        List<Long> todas = List.copyOf(transacciones);
        for (int desde = 0; desde < todas.size(); desde += BLOQUE_DE_CONSULTA) {
            plantilla.query(
                    """
                    SELECT d.transaccion_id, e.numero_documento_erp
                    FROM exportacion_detalle d JOIN exportaciones_erp e ON e.id = d.exportacion_id
                    WHERE d.transaccion_id IN (:transacciones) AND NOT d.anulada AND e.estado = 'CONTABILIZADA'
                    """,
                    new MapSqlParameterSource(
                            "transacciones", todas.subList(desde, Math.min(desde + BLOQUE_DE_CONSULTA, todas.size()))),
                    (RowCallbackHandler) fila ->
                            documentos.put(fila.getLong("transaccion_id"), fila.getString("numero_documento_erp")));
        }
        return documentos;
    }

    /** El número de documento del ERP de cada sobrante que entró en una exportación contabilizada y no anulada. */
    public Map<Long, String> documentosDeSobrantes(Collection<Long> sobrantes) {
        Map<Long, String> documentos = new HashMap<>();
        if (sobrantes.isEmpty()) {
            return documentos;
        }
        plantilla.query(
                """
                SELECT d.sobrante_id, e.numero_documento_erp
                FROM exportacion_detalle d JOIN exportaciones_erp e ON e.id = d.exportacion_id
                WHERE d.sobrante_id = ANY(CAST(:sobrantes AS bigint[])) AND NOT d.anulada AND e.estado = 'CONTABILIZADA'
                """, new MapSqlParameterSource("sobrantes", ListaDeIds.comoArreglo(sobrantes)), (RowCallbackHandler)
                        fila -> documentos.put(fila.getLong("sobrante_id"), fila.getString("numero_documento_erp")));
        return documentos;
    }

    /** Un archivo al ERP con su estado, para la lista del corte (SCR-013; AP-228). */
    public record ExportacionListada(
            long id,
            UUID grupo,
            long corteId,
            long bancoId,
            String plantilla,
            LocalDate fechaContable,
            int totalLineas,
            BigDecimal totalValor,
            String hash,
            String estado,
            OffsetDateTime generadaAt,
            String numeroDocumentoErp,
            OffsetDateTime contabilizadoAt,
            String errorDetalle) {}

    private static final String COLUMNAS_LISTADA = "id, grupo_export, corte_id, banco_id, plantilla, fecha_contable,"
            + " total_lineas, total_valor, hash_sha256, estado, created_at, numero_documento_erp, contabilizado_at,"
            + " error_detalle";

    /** Las exportaciones, de la más reciente a la más antigua; un filtro nulo no filtra. */
    public List<ExportacionListada> lista(Long corteId, Long bancoId, String estado) {
        return plantilla.query(
                "SELECT " + COLUMNAS_LISTADA + " FROM exportaciones_erp"
                        + " WHERE (CAST(:corte AS bigint) IS NULL OR corte_id = CAST(:corte AS bigint))"
                        + " AND (CAST(:banco AS bigint) IS NULL OR banco_id = CAST(:banco AS bigint))"
                        + " AND (CAST(:estado AS text) IS NULL OR estado = CAST(:estado AS text))"
                        + " ORDER BY created_at DESC, id DESC",
                new MapSqlParameterSource("corte", corteId)
                        .addValue("banco", bancoId)
                        .addValue("estado", estado),
                (fila, n) -> listada(fila));
    }

    public Optional<ExportacionListada> listadaPorId(long id) {
        return plantilla
                .query(
                        "SELECT " + COLUMNAS_LISTADA + " FROM exportaciones_erp WHERE id = :id",
                        new MapSqlParameterSource("id", id),
                        (fila, n) -> listada(fila))
                .stream()
                .findFirst();
    }

    /** @return si pasó de uno de los estados de partida al de llegada (EST-07) */
    public boolean cambiarEstado(long id, Collection<String> desde, String hasta) {
        return plantilla.update(
                        "UPDATE exportaciones_erp SET estado = :hasta WHERE id = :id AND estado IN (:desde)",
                        new MapSqlParameterSource("id", id)
                                .addValue("desde", desde)
                                .addValue("hasta", hasta))
                == 1;
    }

    /** @return si quedó contabilizado con su documento (EST-07: solo desde entregado) */
    public boolean contabilizar(long id, String numeroDocumento, OffsetDateTime ahora) {
        return plantilla.update(
                        "UPDATE exportaciones_erp SET estado = 'CONTABILIZADA', numero_documento_erp = :numero,"
                                + " contabilizado_at = :ahora WHERE id = :id AND estado = 'DEPOSITADA'",
                        new MapSqlParameterSource("id", id)
                                .addValue("numero", numeroDocumento)
                                .addValue("ahora", ahora))
                == 1;
    }

    /** @return si quedó rechazado por el ERP con su motivo (EST-07: solo desde entregado) */
    public boolean rechazar(long id, String errorDetalle) {
        return plantilla.update(
                        "UPDATE exportaciones_erp SET estado = 'FALLIDA', error_detalle = :detalle"
                                + " WHERE id = :id AND estado = 'DEPOSITADA'",
                        new MapSqlParameterSource("id", id).addValue("detalle", errorDetalle))
                == 1;
    }

    /** Los vales de las líneas vivas de una exportación. */
    public List<Long> valesDe(long exportacionId) {
        return plantilla.queryForList(
                "SELECT transaccion_id FROM exportacion_detalle WHERE exportacion_id = :id AND NOT anulada"
                        + " AND transaccion_id IS NOT NULL ORDER BY nro_linea",
                new MapSqlParameterSource("id", exportacionId),
                Long.class);
    }

    /** Las líneas de una exportación anulada dejan de contar: sus vales se pueden exportar otra vez (VF-36). */
    public int anularDetalle(long exportacionId) {
        return plantilla.update(
                "UPDATE exportacion_detalle SET anulada = true WHERE exportacion_id = :id AND NOT anulada",
                new MapSqlParameterSource("id", exportacionId));
    }

    private static ExportacionListada listada(ResultSet fila) throws SQLException {
        return new ExportacionListada(
                fila.getLong("id"),
                fila.getObject("grupo_export", UUID.class),
                fila.getLong("corte_id"),
                fila.getLong("banco_id"),
                fila.getString("plantilla"),
                fila.getObject("fecha_contable", LocalDate.class),
                fila.getInt("total_lineas"),
                fila.getBigDecimal("total_valor"),
                fila.getString("hash_sha256"),
                fila.getString("estado"),
                fila.getObject("created_at", OffsetDateTime.class),
                fila.getString("numero_documento_erp"),
                fila.getObject("contabilizado_at", OffsetDateTime.class),
                fila.getString("error_detalle"));
    }
}
