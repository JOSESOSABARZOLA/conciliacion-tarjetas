package com.veris.conciliacion.batch.persistencia.errores;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * El rastro de un error de la bandeja (OPA-081; HU-040, HU-051; AP-276), solo lectura: el error, su vale y el archivo
 * de donde vino, la corrida que lo clasificó, las cuentas por cobrar candidatas y parecidas, y su historia. Es un
 * modelo de lectura de la bandeja, como el de los cruces propuestos (AP-264): lee las tablas de otras áreas sin
 * escribirlas.
 */
@Repository
public class RastroDeErrorRepository {

    private static final String TABLA_ERRORES = "errores_conciliacion";

    private static final String PARTIDA = """
            p.id, p.asiento_erp, coalesce(p.valores_originales->>'lote', p.lote) AS lote_original,
            coalesce(p.valores_originales->>'voucher', p.voucher) AS voucher_original,
            coalesce(p.valores_originales->>'autorizacion', p.autorizacion) AS autorizacion_original,
            p.lote, p.voucher, p.autorizacion, p.fecha, p.valor, p.perfil_contable,
            EXISTS (SELECT 1 FROM matches m WHERE m.identidad_hash = p.identidad_hash
                    AND m.estado IN ('PROPUESTO','CONFIRMADO') AND m.transaccion_id <> :vale) AS cruzada""";

    private final JdbcClient jdbc;

    public RastroDeErrorRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Un archivo recibido, como se nombra en el rastro. */
    public record ArchivoFila(long id, String nombre, OffsetDateTime recibidoAt, String origen) {}

    /**
     * El error y su vale, con las llaves normalizadas con que cruza y el registro tal como llegó.
     *
     * @param candidatos las candidatas guardadas con el error, en JSON, o nulo
     * @param raw el registro original del vale, en JSON, por columna
     */
    public record ErrorYVale(
            long id,
            String estado,
            String motivo,
            String detalle,
            OffsetDateTime abiertoAt,
            Long corridaId,
            int intentosReproceso,
            String candidatos,
            Long resueltoMatchId,
            OffsetDateTime resueltoAt,
            Long resueltoPor,
            long transaccionId,
            long corteId,
            Integer fila,
            String liquidacion,
            String lote,
            String voucher,
            String autorizacion,
            LocalDate fecha,
            BigDecimal valor,
            String raw,
            ArchivoFila archivo,
            Optional<ArchivoFila> entrega) {}

    /** La corrida, la versión de su pack y la carga del reporte de AX que usó. */
    public record CorridaFila(long id, String packVersion, Optional<ArchivoFila> reporteAx) {}

    /**
     * Una cuenta por cobrar: las llaves como están en AX y normalizadas, para comparar con las del vale.
     *
     * @param cruzadaConOtroVale si tiene un cruce vivo, propuesto o confirmado, con otro vale
     */
    public record PartidaFila(
            long id,
            String asiento,
            String loteOriginal,
            String voucherOriginal,
            String autorizacionOriginal,
            String lote,
            String voucher,
            String autorizacion,
            LocalDate fecha,
            BigDecimal valor,
            String perfil,
            boolean cruzadaConOtroVale) {}

    /**
     * Un error de un vale.
     *
     * @param abierto si sigue en la bandeja: ni resuelto ni descartado
     */
    public record ErrorDelValeFila(
            long id, String estado, String motivo, OffsetDateTime abiertoAt, Long corridaId, boolean abierto) {}

    /** Un evento de la auditoría sobre el error, con quién lo hizo y su contexto en JSON. */
    public record EventoFila(OffsetDateTime fecha, String quien, String accion, String descripcion, String contexto) {}

    /** Un cruce propuesto que una persona rechazó para el vale, con su motivo. */
    public record RechazoFila(OffsetDateTime fecha, String quien, String asiento, String motivo) {}

    /** Lo que el Excel de errores añade a cada error de la bandeja (OPA-048; AP-276). */
    public record ComplementoFila(
            long errorId,
            LocalDate fecha,
            String liquidacion,
            String archivo,
            Integer fila,
            String candidatas,
            Long corridaId,
            OffsetDateTime abiertoAt,
            int intentosReproceso,
            String ultimaAccion,
            String ultimaQuien,
            OffsetDateTime ultimaFecha) {}

    public Optional<ErrorYVale> errorYVale(long errorId) {
        return jdbc.sql("""
                        SELECT e.id, e.estado, e.motivo, e.detalle, e.created_at, e.corrida_id, e.corte_id,
                               e.intentos_reproceso,
                               e.candidatos::text AS candidatos, e.resuelto_match_id, e.resuelto_at, e.resuelto_por,
                               t.id AS transaccion_id, t.nro_linea, t.numero_liquidacion, t.lote, t.voucher,
                               t.autorizacion, t.fecha_transaccion, t.valor_bruto, t.raw::text AS raw,
                               a.id AS archivo_id, a.nombre_original AS archivo_nombre,
                               a.recibido_at AS archivo_recibido, a.origen AS archivo_origen,
                               z.id AS entrega_id, z.nombre_original AS entrega_nombre,
                               z.recibido_at AS entrega_recibido, z.origen AS entrega_origen
                        FROM errores_conciliacion e
                        JOIN transacciones_canonicas t ON t.id = e.transaccion_id
                        JOIN archivos_ingestados a ON a.id = t.archivo_id
                        LEFT JOIN archivos_ingestados z ON z.id = a.archivo_padre_id
                        WHERE e.id = :id""")
                .param("id", errorId)
                .query((fila, n) -> new ErrorYVale(
                        fila.getLong("id"),
                        fila.getString("estado"),
                        fila.getString("motivo"),
                        fila.getString("detalle"),
                        fila.getObject("created_at", OffsetDateTime.class),
                        fila.getObject("corrida_id", Long.class),
                        fila.getInt("intentos_reproceso"),
                        fila.getString("candidatos"),
                        fila.getObject("resuelto_match_id", Long.class),
                        fila.getObject("resuelto_at", OffsetDateTime.class),
                        fila.getObject("resuelto_por", Long.class),
                        fila.getLong("transaccion_id"),
                        fila.getLong("corte_id"),
                        fila.getObject("nro_linea", Integer.class),
                        fila.getString("numero_liquidacion"),
                        fila.getString("lote"),
                        fila.getString("voucher"),
                        fila.getString("autorizacion"),
                        fila.getObject("fecha_transaccion", LocalDate.class),
                        fila.getBigDecimal("valor_bruto"),
                        fila.getString("raw"),
                        archivo(fila, "archivo").orElseThrow(),
                        archivo(fila, "entrega")))
                .optional();
    }

    public Optional<CorridaFila> corrida(long corridaId) {
        return jdbc.sql("""
                        SELECT c.id, c.pack_version, r.id AS reporte_id, r.nombre_original AS reporte_nombre,
                               r.recibido_at AS reporte_recibido, r.origen AS reporte_origen
                        FROM corridas c LEFT JOIN archivos_ingestados r ON r.id = c.carga_reporte_id
                        WHERE c.id = :id""")
                .param("id", corridaId)
                .query((fila, n) ->
                        new CorridaFila(fila.getLong("id"), fila.getString("pack_version"), archivo(fila, "reporte")))
                .optional();
    }

    /** Las cuentas por cobrar de los ids, en orden de id. */
    public List<PartidaFila> partidas(List<Long> ids, long transaccionId) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("SELECT " + PARTIDA + " FROM partidas_abiertas_erp p WHERE p.id IN (:ids) ORDER BY p.id")
                .param("ids", ids)
                .param("vale", transaccionId)
                .query((fila, n) -> partida(fila))
                .list();
    }

    /** Las cuentas por cobrar de una carga con el lote y el voucher del vale, sin las excluidas, hasta un máximo. */
    public List<PartidaFila> parecidas(
            long cargaId, String lote, String voucher, List<Long> excluidas, long transaccionId, int maximo) {
        List<Long> sin = excluidas.isEmpty() ? List.of(-1L) : excluidas;
        return jdbc.sql(
                        "SELECT " + PARTIDA + " FROM partidas_abiertas_erp p WHERE p.archivo_id = :carga"
                                + " AND p.lote = :lote AND p.voucher = :voucher AND p.id NOT IN (:sin) ORDER BY p.id LIMIT :maximo")
                .param("carga", cargaId)
                .param("lote", lote)
                .param("voucher", voucher)
                .param("sin", sin)
                .param("vale", transaccionId)
                .param("maximo", maximo)
                .query((fila, n) -> partida(fila))
                .list();
    }

    /** Los errores de un vale, del primero al último (OPA-086). */
    public List<ErrorDelValeFila> erroresDelVale(long transaccionId) {
        return jdbc.sql("""
                        SELECT id, estado, motivo, created_at, corrida_id,
                               estado NOT IN ('RESUELTO_MATCH','RESUELTO_SOBRANTE','DESCARTADO') AS abierto
                        FROM errores_conciliacion WHERE transaccion_id = :vale ORDER BY id""")
                .param("vale", transaccionId)
                .query((fila, n) -> new ErrorDelValeFila(
                        fila.getLong("id"),
                        fila.getString("estado"),
                        fila.getString("motivo"),
                        fila.getObject("created_at", OffsetDateTime.class),
                        fila.getObject("corrida_id", Long.class),
                        fila.getBoolean("abierto")))
                .list();
    }

    /** La auditoría del error, en orden. */
    public List<EventoFila> eventos(long errorId) {
        return jdbc.sql("""
                        SELECT au.created_at, u.nombre, au.accion, aa.descripcion, au.contexto::text AS contexto
                        FROM auditoria au
                        JOIN acciones_auditoria aa ON aa.codigo = au.accion
                        LEFT JOIN usuarios u ON u.id = au.usuario_id
                        WHERE au.tabla = :tabla AND au.registro_id = :id
                        ORDER BY au.created_at, au.id""")
                .param("tabla", TABLA_ERRORES)
                .param("id", errorId)
                .query((fila, n) -> new EventoFila(
                        fila.getObject("created_at", OffsetDateTime.class),
                        fila.getString("nombre"),
                        fila.getString("accion"),
                        fila.getString("descripcion"),
                        fila.getString("contexto")))
                .list();
    }

    /** Los cruces propuestos que una persona rechazó para el vale, con el motivo de la auditoría. */
    public List<RechazoFila> rechazos(long transaccionId) {
        return jdbc.sql("""
                        SELECT m.rechazado_at, u.nombre, p.asiento_erp,
                               (SELECT au.contexto->>'motivo' FROM auditoria au
                                WHERE au.tabla = 'matches' AND au.registro_id = m.id AND au.accion = 'MATCH_RECHAZADO'
                                ORDER BY au.id DESC LIMIT 1) AS motivo
                        FROM matches m
                        LEFT JOIN usuarios u ON u.id = m.rechazado_por
                        LEFT JOIN partidas_abiertas_erp p ON p.id = m.partida_erp_id
                        WHERE m.transaccion_id = :vale AND m.estado = 'RECHAZADO'
                        ORDER BY m.rechazado_at, m.id""")
                .param("vale", transaccionId)
                .query((fila, n) -> new RechazoFila(
                        fila.getObject("rechazado_at", OffsetDateTime.class),
                        fila.getString("nombre"),
                        fila.getString("asiento_erp"),
                        fila.getString("motivo")))
                .list();
    }

    /** El asiento de la cuenta por cobrar de un cruce. */
    public Optional<String> asientoDelCruce(long matchId) {
        return jdbc.sql("SELECT p.asiento_erp FROM matches m JOIN partidas_abiertas_erp p ON p.id = m.partida_erp_id"
                        + " WHERE m.id = :id")
                .param("id", matchId)
                .query(String.class)
                .optional();
    }

    /** El nombre de un usuario. */
    public Optional<String> nombre(long usuarioId) {
        return jdbc.sql("SELECT nombre FROM usuarios WHERE id = :id")
                .param("id", usuarioId)
                .query(String.class)
                .optional();
    }

    /** Lo que el Excel de errores añade a cada error del corte, en orden de id. */
    public List<ComplementoFila> complementosDelCorte(long corteId) {
        List<ComplementoFila> complementos = new ArrayList<>();
        jdbc.sql("""
                        SELECT e.id, t.fecha_transaccion, t.numero_liquidacion, a.nombre_original, t.nro_linea,
                               e.corrida_id, e.created_at, e.intentos_reproceso,
                               (SELECT string_agg(coalesce(p.asiento_erp, '—') || ' (' || p.valor::text || ')', '; '
                                                  ORDER BY p.id)
                                FROM jsonb_array_elements(coalesce(e.candidatos, '[]'::jsonb)) AS c(candidata)
                                JOIN partidas_abiertas_erp p ON p.id = CAST(c.candidata->>'partida_erp_id' AS bigint))
                                   AS candidatas,
                               ua.descripcion AS ultima_accion, ua.nombre AS ultima_quien, ua.created_at AS ultima_fecha
                        FROM errores_conciliacion e
                        JOIN transacciones_canonicas t ON t.id = e.transaccion_id
                        JOIN archivos_ingestados a ON a.id = t.archivo_id
                        LEFT JOIN LATERAL (
                            SELECT aa.descripcion, u.nombre, au.created_at
                            FROM auditoria au
                            JOIN acciones_auditoria aa ON aa.codigo = au.accion
                            LEFT JOIN usuarios u ON u.id = au.usuario_id
                            WHERE au.tabla = :tabla AND au.registro_id = e.id
                            ORDER BY au.created_at DESC, au.id DESC LIMIT 1) ua ON true
                        WHERE e.corte_id = :corte
                        ORDER BY e.id""").param("tabla", TABLA_ERRORES).param("corte", corteId).query(fila -> {
            complementos.add(new ComplementoFila(
                    fila.getLong("id"),
                    fila.getObject("fecha_transaccion", LocalDate.class),
                    fila.getString("numero_liquidacion"),
                    fila.getString("nombre_original"),
                    fila.getObject("nro_linea", Integer.class),
                    fila.getString("candidatas"),
                    fila.getObject("corrida_id", Long.class),
                    fila.getObject("created_at", OffsetDateTime.class),
                    fila.getInt("intentos_reproceso"),
                    fila.getString("ultima_accion"),
                    fila.getString("ultima_quien"),
                    fila.getObject("ultima_fecha", OffsetDateTime.class)));
        });
        return complementos;
    }

    private static Optional<ArchivoFila> archivo(ResultSet fila, String prefijo) throws SQLException {
        Long id = fila.getObject(prefijo + "_id", Long.class);
        if (id == null) {
            return Optional.empty();
        }
        return Optional.of(new ArchivoFila(
                id,
                fila.getString(prefijo + "_nombre"),
                fila.getObject(prefijo + "_recibido", OffsetDateTime.class),
                fila.getString(prefijo + "_origen")));
    }

    private static PartidaFila partida(ResultSet fila) throws SQLException {
        return new PartidaFila(
                fila.getLong("id"),
                fila.getString("asiento_erp"),
                fila.getString("lote_original"),
                fila.getString("voucher_original"),
                fila.getString("autorizacion_original"),
                fila.getString("lote"),
                fila.getString("voucher"),
                fila.getString("autorizacion"),
                fila.getObject("fecha", LocalDate.class),
                fila.getBigDecimal("valor"),
                fila.getString("perfil_contable"),
                fila.getBoolean("cruzada"));
    }
}
