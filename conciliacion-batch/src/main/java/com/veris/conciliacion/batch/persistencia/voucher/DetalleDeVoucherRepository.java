package com.veris.conciliacion.batch.persistencia.voucher;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * El detalle de un voucher (OPA-086; HU-051; AP-302), solo lectura: el vale y el archivo de donde vino, sus cruces, sus
 * cálculos vigentes y su sobrante. Es un modelo de lectura, como el rastro de un error (AP-276): lee las tablas de otras
 * áreas sin escribirlas.
 */
@Repository
public class DetalleDeVoucherRepository {

    private static final String TABLA_SOBRANTES = "sobrantes";

    private final JdbcClient jdbc;

    public DetalleDeVoucherRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Un archivo recibido, como se nombra en el detalle. */
    public record ArchivoFila(long id, String nombre, OffsetDateTime recibidoAt, String origen) {}

    /**
     * El vale, con el nombre de su liquidador y del que lo reclasificó si lo hubo.
     *
     * @param raw el registro como llegó, en JSON, por columna
     * @param valoresOriginales el valor original de cada campo que una transformación cambió, en JSON, o nulo
     * @param columnas las columnas del vale como textos, en JSON, para leer el valor transformado de cada campo
     */
    public record ValeFila(
            long id,
            long corteId,
            long bancoId,
            long bankPackId,
            String banco,
            String bancoReclasificado,
            Integer fila,
            String liquidacion,
            String lote,
            String voucher,
            String autorizacion,
            String marca,
            String marcaReclasificada,
            LocalDate fecha,
            BigDecimal valor,
            String estado,
            boolean esRechazo,
            String raw,
            String valoresOriginales,
            String columnas,
            ArchivoFila archivo,
            Optional<ArchivoFila> entrega) {}

    /**
     * La cuenta por cobrar de un cruce: sus llaves como están en el ERP, para mostrarlas, y normalizadas, para compararlas
     * con las del vale.
     */
    public record PartidaFila(
            long id,
            String loteOriginal,
            String voucherOriginal,
            String autorizacionOriginal,
            String lote,
            String voucher,
            String autorizacion,
            LocalDate fecha,
            BigDecimal valor,
            String asiento,
            String perfil) {}

    /** Un cruce del vale, en cualquier estado, con los nombres de quien lo confirmó, lo rechazó o lo deshizo. */
    public record CruceFila(
            long id,
            String tipo,
            String estado,
            String regla,
            Long corridaId,
            BigDecimal diferenciaValor,
            OffsetDateTime creadoAt,
            String confirmadoPor,
            OffsetDateTime confirmadoAt,
            String rechazadoPor,
            OffsetDateTime rechazadoAt,
            String motivoDelRechazo,
            String deshechoPor,
            OffsetDateTime deshechoAt,
            PartidaFila partida) {}

    /** Un cálculo vigente del vale, con la versión del pack de la corrida que lo hizo. */
    public record CalculoFila(
            String concepto,
            BigDecimal base,
            BigDecimal tasa,
            BigDecimal valor,
            String regla,
            long corridaId,
            String packVersion) {}

    /** Un sobrante del vale. */
    public record SobranteFila(long id, String estado, BigDecimal valor, Long corridaId, OffsetDateTime creadoAt) {}

    /** Un evento de la auditoría, con quién lo hizo. */
    public record EventoFila(OffsetDateTime fecha, String quien, String descripcion) {}

    public Optional<ValeFila> vale(long transaccionId) {
        return jdbc.sql("""
                        SELECT t.id, t.corte_id, t.banco_id, t.bank_pack_id, b.nombre AS banco,
                               br.nombre AS banco_reclasificado, t.nro_linea, t.numero_liquidacion, t.lote, t.voucher,
                               t.autorizacion, t.marca, t.marca_reclasificada, t.fecha_transaccion, t.valor_bruto,
                               t.estado, t.es_rechazo, t.raw::text AS raw,
                               t.valores_originales::text AS valores_originales,
                               (SELECT jsonb_object_agg(c.key, c.value #>> '{}')
                                FROM jsonb_each(to_jsonb(t) - 'raw' - 'valores_originales') AS c)::text AS columnas,
                               a.id AS archivo_id, a.nombre_original AS archivo_nombre,
                               a.recibido_at AS archivo_recibido, a.origen AS archivo_origen,
                               z.id AS entrega_id, z.nombre_original AS entrega_nombre,
                               z.recibido_at AS entrega_recibido, z.origen AS entrega_origen
                        FROM transacciones_canonicas t
                        JOIN bancos b ON b.id = t.banco_id
                        LEFT JOIN bancos br ON br.id = t.banco_reclasificado_id
                        JOIN archivos_ingestados a ON a.id = t.archivo_id
                        LEFT JOIN archivos_ingestados z ON z.id = a.archivo_padre_id
                        WHERE t.id = :id""")
                .param("id", transaccionId)
                .query((fila, n) -> new ValeFila(
                        fila.getLong("id"),
                        fila.getLong("corte_id"),
                        fila.getLong("banco_id"),
                        fila.getLong("bank_pack_id"),
                        fila.getString("banco"),
                        fila.getString("banco_reclasificado"),
                        fila.getObject("nro_linea", Integer.class),
                        fila.getString("numero_liquidacion"),
                        fila.getString("lote"),
                        fila.getString("voucher"),
                        fila.getString("autorizacion"),
                        fila.getString("marca"),
                        fila.getString("marca_reclasificada"),
                        fila.getObject("fecha_transaccion", LocalDate.class),
                        fila.getBigDecimal("valor_bruto"),
                        fila.getString("estado"),
                        fila.getBoolean("es_rechazo"),
                        fila.getString("raw"),
                        fila.getString("valores_originales"),
                        fila.getString("columnas"),
                        archivo(fila, "archivo").orElseThrow(),
                        archivo(fila, "entrega")))
                .optional();
    }

    /** Los cruces del vale, del primero al último. */
    public List<CruceFila> cruces(long transaccionId) {
        return jdbc.sql("""
                        SELECT m.id, m.tipo, m.estado, m.regla_aplicada, m.corrida_id, m.diferencia_valor, m.created_at,
                               uc.nombre AS confirmado_por, m.confirmado_at, ur.nombre AS rechazado_por, m.rechazado_at,
                               (SELECT au.contexto->>'motivo' FROM auditoria au
                                WHERE au.tabla = 'matches' AND au.registro_id = m.id AND au.accion = 'MATCH_RECHAZADO'
                                ORDER BY au.id DESC LIMIT 1) AS motivo,
                               ud.nombre AS deshecho_por, m.deshecho_at,
                               p.id AS partida_id, coalesce(p.valores_originales->>'lote', p.lote) AS lote_original,
                               coalesce(p.valores_originales->>'voucher', p.voucher) AS voucher_original,
                               coalesce(p.valores_originales->>'autorizacion', p.autorizacion) AS autorizacion_original,
                               p.lote, p.voucher, p.autorizacion, p.fecha, p.valor, p.asiento_erp, p.perfil_contable
                        FROM matches m
                        JOIN partidas_abiertas_erp p ON p.id = m.partida_erp_id
                        LEFT JOIN usuarios uc ON uc.id = m.confirmado_por
                        LEFT JOIN usuarios ur ON ur.id = m.rechazado_por
                        LEFT JOIN usuarios ud ON ud.id = m.deshecho_por
                        WHERE m.transaccion_id = :vale
                        ORDER BY m.id""")
                .param("vale", transaccionId)
                .query((fila, n) -> new CruceFila(
                        fila.getLong("id"),
                        fila.getString("tipo"),
                        fila.getString("estado"),
                        fila.getString("regla_aplicada"),
                        fila.getObject("corrida_id", Long.class),
                        fila.getBigDecimal("diferencia_valor"),
                        fila.getObject("created_at", OffsetDateTime.class),
                        fila.getString("confirmado_por"),
                        fila.getObject("confirmado_at", OffsetDateTime.class),
                        fila.getString("rechazado_por"),
                        fila.getObject("rechazado_at", OffsetDateTime.class),
                        fila.getString("motivo"),
                        fila.getString("deshecho_por"),
                        fila.getObject("deshecho_at", OffsetDateTime.class),
                        partida(fila)))
                .list();
    }

    /** Los cálculos vigentes del vale, en orden de concepto. */
    public List<CalculoFila> calculos(long transaccionId) {
        return jdbc.sql("""
                        SELECT c.concepto, c.base, c.tasa, c.valor, c.regla, c.corrida_id, co.pack_version
                        FROM calculos c JOIN corridas co ON co.id = c.corrida_id
                        WHERE c.transaccion_id = :vale AND c.vigente
                        ORDER BY c.concepto""")
                .param("vale", transaccionId)
                .query((fila, n) -> new CalculoFila(
                        fila.getString("concepto"),
                        fila.getBigDecimal("base"),
                        fila.getBigDecimal("tasa"),
                        fila.getBigDecimal("valor"),
                        fila.getString("regla"),
                        fila.getLong("corrida_id"),
                        fila.getString("pack_version")))
                .list();
    }

    /** El sobrante vivo del vale o, si no tiene, el último. */
    public Optional<SobranteFila> sobrante(long transaccionId) {
        return jdbc.sql("""
                        SELECT id, estado, valor, corrida_id, created_at FROM sobrantes
                        WHERE transaccion_id = :vale
                        ORDER BY (estado <> 'ANULADO') DESC, id DESC
                        LIMIT 1""")
                .param("vale", transaccionId)
                .query((fila, n) -> new SobranteFila(
                        fila.getLong("id"),
                        fila.getString("estado"),
                        fila.getBigDecimal("valor"),
                        fila.getObject("corrida_id", Long.class),
                        fila.getObject("created_at", OffsetDateTime.class)))
                .optional();
    }

    /** La auditoría de un sobrante, en orden. */
    public List<EventoFila> eventosDelSobrante(long sobranteId) {
        return jdbc.sql("""
                        SELECT au.created_at, u.nombre, aa.descripcion
                        FROM auditoria au
                        JOIN acciones_auditoria aa ON aa.codigo = au.accion
                        LEFT JOIN usuarios u ON u.id = au.usuario_id
                        WHERE au.tabla = :tabla AND au.registro_id = :id
                        ORDER BY au.created_at, au.id""")
                .param("tabla", TABLA_SOBRANTES)
                .param("id", sobranteId)
                .query((fila, n) -> new EventoFila(
                        fila.getObject("created_at", OffsetDateTime.class),
                        fila.getString("nombre"),
                        fila.getString("descripcion")))
                .list();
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
                fila.getLong("partida_id"),
                fila.getString("lote_original"),
                fila.getString("voucher_original"),
                fila.getString("autorizacion_original"),
                fila.getString("lote"),
                fila.getString("voucher"),
                fila.getString("autorizacion"),
                fila.getObject("fecha", LocalDate.class),
                fila.getBigDecimal("valor"),
                fila.getString("asiento_erp"),
                fila.getString("perfil_contable"));
    }
}
