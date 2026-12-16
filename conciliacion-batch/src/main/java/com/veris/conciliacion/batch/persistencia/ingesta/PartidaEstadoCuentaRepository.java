package com.veris.conciliacion.batch.persistencia.ingesta;

import com.veris.conciliacion.batch.persistencia.compartido.ListaDeIds;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Repository;

/**
 * {@code partidas_estado_cuenta}: los movimientos del estado de cuenta del banco receptor (CMP-NOR), inmutables salvo
 * su estado de conciliación (RF-051; V002). Lo usa solo el servicio de la ingesta (R-06).
 */
@Repository
public class PartidaEstadoCuentaRepository {

    /** Un movimiento leído de un estado de cuenta, con su línea y su registro original. */
    public record MovimientoNuevo(
            long archivoId,
            long cuentaBancariaId,
            int nroLinea,
            LocalDate fecha,
            String tipo,
            BigDecimal valor,
            String concepto,
            String referenciaBancaria,
            String liquidacion5d,
            String raw) {}

    /** Un movimiento como está en la tabla. */
    public record MovimientoFila(
            long id,
            long cuentaBancariaId,
            LocalDate fecha,
            String tipo,
            BigDecimal valor,
            String concepto,
            String referenciaBancaria,
            String liquidacion5d,
            String estadoConciliacion) {}

    /**
     * Un movimiento entra una vez por cuenta (D-4): el mismo que llega en otro estado de cuenta, con la misma fecha,
     * tipo, valor, documento y concepto, no se repite (provisional hasta Q-98).
     */
    private static final String INSERTAR = """
            INSERT INTO partidas_estado_cuenta (archivo_id, cuenta_bancaria_id, nro_linea, fecha, tipo, valor, concepto,
                                                referencia_bancaria, liquidacion_5d, raw)
            SELECT CAST(:archivo AS bigint), CAST(:cuenta AS bigint), CAST(:linea AS integer), CAST(:fecha AS date),
                   CAST(:tipo AS text), CAST(:valor AS numeric), CAST(:concepto AS text), CAST(:referencia AS text),
                   CAST(:liquidacion5d AS text), CAST(:raw AS jsonb)
            WHERE NOT EXISTS (SELECT 1 FROM partidas_estado_cuenta p
                              WHERE p.cuenta_bancaria_id = CAST(:cuenta AS bigint) AND p.fecha = CAST(:fecha AS date)
                                AND p.tipo = CAST(:tipo AS text) AND p.valor = CAST(:valor AS numeric)
                                AND p.referencia_bancaria IS NOT DISTINCT FROM CAST(:referencia AS text)
                                AND p.concepto IS NOT DISTINCT FROM CAST(:concepto AS text)
                                AND p.estado_conciliacion <> 'ANULADA')
            """;

    private static final String COLUMNAS = "id, cuenta_bancaria_id, fecha, tipo, valor, concepto, referencia_bancaria,"
            + " liquidacion_5d, estado_conciliacion";

    private final NamedParameterJdbcTemplate jdbc;

    public PartidaEstadoCuentaRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** La tabla está particionada por mes: cada mes necesita su partición antes de insertar. */
    public void asegurarParticiones(Set<LocalDate> meses) {
        for (LocalDate mes : meses) {
            jdbc.queryForList(
                    "SELECT fn_asegurar_particion_mensual('partidas_estado_cuenta', :mes)",
                    new MapSqlParameterSource("mes", mes));
        }
    }

    /** @return cuántos movimientos entraron; los repetidos de otro estado de cuenta, no */
    public int insertar(List<MovimientoNuevo> movimientos) {
        SqlParameterSource[] lote = movimientos.stream()
                .map(movimiento -> new MapSqlParameterSource("archivo", movimiento.archivoId())
                        .addValue("cuenta", movimiento.cuentaBancariaId())
                        .addValue("linea", movimiento.nroLinea())
                        .addValue("fecha", movimiento.fecha())
                        .addValue("tipo", movimiento.tipo())
                        .addValue("valor", movimiento.valor())
                        .addValue("concepto", movimiento.concepto())
                        .addValue("referencia", movimiento.referenciaBancaria())
                        .addValue("liquidacion5d", movimiento.liquidacion5d())
                        .addValue("raw", movimiento.raw()))
                .toArray(SqlParameterSource[]::new);
        // Se cuenta antes y después, y no con lo que devuelve el lote: con el lote reescrito (OPT-04 (a)) el
        // controlador devuelve SUCCESS_NO_INFO (-2) por sentencia, y ON CONFLICT DO NOTHING no dice cuáles entraron
        Set<Long> archivos =
                movimientos.stream().map(MovimientoNuevo::archivoId).collect(Collectors.toSet());
        long antes = contarDe(archivos);
        jdbc.batchUpdate(INSERTAR, lote);
        return Math.toIntExact(contarDe(archivos) - antes);
    }

    /** Cuántas filas tienen unos archivos, contando las que insertó esta transacción. */
    private long contarDe(Set<Long> archivos) {
        if (archivos.isEmpty()) {
            return 0;
        }
        Long filas = jdbc.queryForObject(
                "SELECT count(*) FROM partidas_estado_cuenta WHERE archivo_id IN (:archivos)",
                new MapSqlParameterSource("archivos", archivos),
                Long.class);
        return filas == null ? 0 : filas;
    }

    /** Los créditos de todas las cuentas en un rango de fechas, en orden de fecha. */
    public List<MovimientoFila> creditos(LocalDate desde, LocalDate hasta) {
        return jdbc.query(
                "SELECT " + COLUMNAS + " FROM partidas_estado_cuenta WHERE tipo = 'CREDITO'"
                        + " AND fecha BETWEEN :desde AND :hasta AND estado_conciliacion <> 'ANULADA' ORDER BY fecha, id",
                new MapSqlParameterSource("desde", desde).addValue("hasta", hasta),
                (fila, n) -> fila(fila));
    }

    /** Todos los movimientos de los estados de cuenta cargados, créditos y débitos, en orden de fecha (AP-291). */
    public List<MovimientoFila> todos() {
        return jdbc.query(
                "SELECT " + COLUMNAS + " FROM partidas_estado_cuenta WHERE estado_conciliacion <> 'ANULADA'"
                        + " ORDER BY fecha, id",
                new MapSqlParameterSource(),
                (fila, n) -> fila(fila));
    }

    /** Si ya se cargó algún movimiento de un estado de cuenta. */
    public boolean hayMovimientos() {
        Boolean hay = jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM partidas_estado_cuenta)", new MapSqlParameterSource(), Boolean.class);
        return Boolean.TRUE.equals(hay);
    }

    public List<MovimientoFila> porIds(Collection<Long> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return jdbc.query(
                "SELECT " + COLUMNAS
                        + " FROM partidas_estado_cuenta WHERE id = ANY(CAST(:ids AS bigint[])) ORDER BY fecha, id",
                new MapSqlParameterSource("ids", ListaDeIds.comoArreglo(ids)),
                (fila, n) -> fila(fila));
    }

    /** @return si cambió: solo pasa del estado de partida al de llegada (V002 deja cambiar solo este campo) */
    public boolean cambiarEstado(long id, String desde, String hasta) {
        return jdbc.update(
                        "UPDATE partidas_estado_cuenta SET estado_conciliacion = :hasta"
                                + " WHERE id = :id AND estado_conciliacion = :desde",
                        new MapSqlParameterSource("id", id)
                                .addValue("desde", desde)
                                .addValue("hasta", hasta))
                > 0;
    }

    /** Si alguno de los movimientos de esos archivos ya está conciliado con una liquidación (AP-321). */
    public boolean algunoConciliado(Collection<Long> archivoIds) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM partidas_estado_cuenta WHERE archivo_id IN (:archivos)"
                        + " AND estado_conciliacion = 'CONCILIADA')",
                new MapSqlParameterSource("archivos", archivoIds),
                Boolean.class));
    }

    /**
     * Los movimientos de un estado de cuenta anulado quedan anulados (AP-321): ni se cruzan ni cuentan. Es el único campo
     * que V002 deja cambiar.
     *
     * @return cuántos se anularon
     */
    public int anularDelArchivo(long archivoId) {
        return jdbc.update(
                "UPDATE partidas_estado_cuenta SET estado_conciliacion = 'ANULADA'"
                        + " WHERE archivo_id = :archivo AND estado_conciliacion <> 'ANULADA'",
                new MapSqlParameterSource("archivo", archivoId));
    }

    private static MovimientoFila fila(ResultSet fila) throws SQLException {
        return new MovimientoFila(
                fila.getLong("id"),
                fila.getLong("cuenta_bancaria_id"),
                fila.getObject("fecha", LocalDate.class),
                fila.getString("tipo"),
                fila.getBigDecimal("valor"),
                fila.getString("concepto"),
                fila.getString("referencia_bancaria"),
                fila.getString("liquidacion_5d"),
                fila.getString("estado_conciliacion"));
    }
}
