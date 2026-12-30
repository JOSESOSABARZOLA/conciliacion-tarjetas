package com.veris.conciliacion.batch.persistencia.cruce;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * La vista de los cruces que una persona confirma o rechaza (SCR-009; HU-020; AP-264): cada uno con su vale y su cuenta
 * por cobrar. Solo lee. Las llaves de la cuenta por cobrar salen como están en el ERP, con sus ceros a la izquierda; las
 * que se comparan son las normalizadas.
 */
@Repository
public class CrucePropuestoRepository {

    /**
     * Una cuenta por cobrar libre es candidata de un vale si es de la carga sellada en la corrida del cruce, su
     * identidad no se repite en ella, tiene el lote, el voucher y el valor del vale, no está cruzada con otro vale y
     * nadie rechazó cruzarla con este.
     */
    private static final String ES_CANDIDATA = """
            a.archivo_id = c.carga_reporte_id AND a.identidad_unica
            AND a.lote = t.lote AND a.voucher = t.voucher AND a.valor = t.valor_bruto
            AND NOT EXISTS (SELECT 1 FROM matches o WHERE o.identidad_hash = a.identidad_hash
                            AND o.estado IN ('PROPUESTO','CONFIRMADO') AND o.transaccion_id <> t.id)
            AND NOT EXISTS (SELECT 1 FROM matches r WHERE r.identidad_hash = a.identidad_hash
                            AND r.estado = 'RECHAZADO' AND r.transaccion_id = t.id)
            """;

    private static final String PARTIDA = """
            %1$s.id AS partida_id, coalesce(%1$s.valores_originales->>'lote', %1$s.lote) AS partida_lote,
            coalesce(%1$s.valores_originales->>'voucher', %1$s.voucher) AS partida_voucher,
            coalesce(%1$s.valores_originales->>'autorizacion', %1$s.autorizacion) AS partida_autorizacion,
            %1$s.autorizacion AS partida_autorizacion_normalizada, %1$s.fecha AS partida_fecha,
            %1$s.valor AS partida_valor, %1$s.asiento_erp AS partida_asiento, %1$s.perfil_contable AS partida_perfil,
            %1$s.identidad_hash AS partida_identidad
            """;

    /** Los que el motor concilió solo aunque la autorización no es la misma, para observarlos (AP-542). */
    public static final String OBSERVADO = "OBSERVADO";

    /**
     * Qué cruces son de un estado: los propuestos; o los que confirmó o rechazó una persona. Sin las líneas de una
     * partida en varias líneas, que se concilian en la bandeja de errores (AP-364).
     */
    private static final String DEL_ESTADO = """
            t.corte_id = :corte AND m.estado = :estado
            AND (m.estado <> 'CONFIRMADO' OR m.confirmado_por IS NOT NULL)
            AND NOT m.varias_lineas
            """;

    private static final String OBSERVADOS = """
            t.corte_id = :corte AND m.estado = 'CONFIRMADO' AND m.tipo = 'EXACTO' AND m.confirmado_por IS NULL
            AND t.autorizacion IS DISTINCT FROM p.autorizacion AND t.fecha_transaccion = p.fecha
            """;

    private final JdbcClient jdbc;

    public CrucePropuestoRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** El vale de un cruce, con sus llaves como se comparan. */
    public record ValeFila(
            long id,
            long corteId,
            Long liquidacionId,
            String numeroLiquidacion,
            String lote,
            String voucher,
            String autorizacion,
            LocalDate fecha,
            BigDecimal valor) {}

    /**
     * Una cuenta por cobrar de un cruce.
     *
     * @param autorizacionNormalizada la que se compara con la del vale
     */
    public record PartidaFila(
            long id,
            String identidadHash,
            String lote,
            String voucher,
            String autorizacion,
            String autorizacionNormalizada,
            LocalDate fecha,
            BigDecimal valor,
            String asiento,
            String perfil) {}

    /**
     * Un cruce con sus dos lados y cuántas otras candidatas tiene su vale.
     *
     * @param tipo {@code EXACTO}, {@code DEBIL} o {@code MANUAL}
     * @param bankPackId el pack con que se cruzó
     */
    public record CruceFila(
            long id,
            String estado,
            String regla,
            ValeFila vale,
            PartidaFila partida,
            int candidatasAlternas,
            String tipo,
            long bankPackId) {}

    /**
     * Otra cuenta por cobrar con el lote y el voucher del vale de un cruce (AP-312).
     *
     * @param lote el lote normalizado, el que se compara con el del vale
     * @param voucher el voucher normalizado
     * @param cruzadaConOtroVale si tiene un cruce vivo, propuesto o confirmado, con otro vale
     */
    public record OtraFila(
            long matchId, PartidaFila partida, String lote, String voucher, boolean cruzadaConOtroVale) {}

    public long contar(long corteId, String estado) {
        return conSuFiltro(
                        "SELECT count(*) FROM matches m JOIN transacciones_canonicas t ON t.id = m.transaccion_id"
                                + " JOIN partidas_abiertas_erp p ON p.id = m.partida_erp_id WHERE ",
                        "",
                        corteId,
                        estado)
                .query(Long.class)
                .single();
    }

    /** Los cruces de un corte en un estado, en orden de id. */
    public List<CruceFila> pagina(long corteId, String estado, int tamano, long desde) {
        return conSuFiltro(cruces() + " WHERE ", " ORDER BY m.id LIMIT :tamano OFFSET :desde", corteId, estado)
                .param("tamano", tamano)
                .param("desde", desde)
                .query(CrucePropuestoRepository::cruce)
                .list();
    }

    private JdbcClient.StatementSpec conSuFiltro(String antes, String despues, long corteId, String estado) {
        if (OBSERVADO.equals(estado)) {
            return jdbc.sql(antes + OBSERVADOS + despues).param("corte", corteId);
        }
        return jdbc.sql(antes + DEL_ESTADO + despues).param("corte", corteId).param("estado", estado);
    }

    public Optional<CruceFila> porId(long matchId) {
        return jdbc.sql(cruces() + " WHERE m.id = :id")
                .param("id", matchId)
                .query(CrucePropuestoRepository::cruce)
                .optional();
    }

    /**
     * Las cuentas por cobrar que se pueden cruzar con el vale de un cruce, en orden de id. La de un cruce propuesto está
     * entre ellas: su propio cruce no la quita.
     */
    public List<PartidaFila> candidatas(long matchId) {
        return jdbc.sql("SELECT " + PARTIDA.formatted("a") + """
                        FROM matches m
                        JOIN transacciones_canonicas t ON t.id = m.transaccion_id
                        JOIN corridas c ON c.id = m.corrida_id
                        JOIN partidas_abiertas_erp a ON
                        """ + ES_CANDIDATA + " WHERE m.id = :id ORDER BY a.id")
                .param("id", matchId)
                .query(CrucePropuestoRepository::partida)
                .list();
    }

    /**
     * Las otras cuentas por cobrar de cada cruce: las de la carga del reporte de su corrida con el lote y el voucher de su
     * vale, sin la del cruce, en orden de id y hasta un máximo por cruce (AP-312).
     */
    public List<OtraFila> otrasDelLoteYVoucher(List<Long> matchIds, int maximo) {
        if (matchIds.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("SELECT * FROM (SELECT m.id AS match_id, a.lote AS lote_normalizado,"
                        + " a.voucher AS voucher_normalizado, " + PARTIDA.formatted("a") + ","
                        + " EXISTS (SELECT 1 FROM matches o WHERE o.identidad_hash = a.identidad_hash"
                        + " AND o.estado IN ('PROPUESTO','CONFIRMADO') AND o.transaccion_id <> t.id) AS cruzada,"
                        + " row_number() OVER (PARTITION BY m.id ORDER BY a.id) AS orden"
                        + " FROM matches m"
                        + " JOIN transacciones_canonicas t ON t.id = m.transaccion_id"
                        + " JOIN corridas c ON c.id = m.corrida_id"
                        + " JOIN partidas_abiertas_erp a ON a.archivo_id = c.carga_reporte_id"
                        + " AND a.lote = t.lote AND a.voucher = t.voucher AND a.id <> m.partida_erp_id"
                        + " WHERE m.id IN (:ids)) otras"
                        + " WHERE orden <= :maximo ORDER BY match_id, partida_id")
                .param("ids", matchIds)
                .param("maximo", maximo)
                .query((fila, numero) -> new OtraFila(
                        fila.getLong("match_id"),
                        partida(fila, numero),
                        fila.getString("lote_normalizado"),
                        fila.getString("voucher_normalizado"),
                        fila.getBoolean("cruzada")))
                .list();
    }

    private static String cruces() {
        return "SELECT m.id, m.estado, m.regla_aplicada, m.tipo, m.bank_pack_id,"
                + " t.id AS transaccion_id, t.corte_id, t.liquidacion_id, t.numero_liquidacion,"
                + " t.lote, t.voucher, t.autorizacion, t.fecha_transaccion, t.valor_bruto, "
                + PARTIDA.formatted("p")
                + ", (SELECT count(*) FROM corridas c JOIN partidas_abiertas_erp a ON "
                + ES_CANDIDATA
                + " WHERE c.id = m.corrida_id AND a.id <> p.id) AS alternas"
                + " FROM matches m JOIN transacciones_canonicas t ON t.id = m.transaccion_id"
                + " JOIN partidas_abiertas_erp p ON p.id = m.partida_erp_id";
    }

    private static CruceFila cruce(ResultSet fila, int numero) throws SQLException {
        return new CruceFila(
                fila.getLong("id"),
                fila.getString("estado"),
                fila.getString("regla_aplicada"),
                new ValeFila(
                        fila.getLong("transaccion_id"),
                        fila.getLong("corte_id"),
                        fila.getObject("liquidacion_id", Long.class),
                        fila.getString("numero_liquidacion"),
                        fila.getString("lote"),
                        fila.getString("voucher"),
                        fila.getString("autorizacion"),
                        fila.getObject("fecha_transaccion", LocalDate.class),
                        fila.getBigDecimal("valor_bruto")),
                partida(fila, numero),
                fila.getInt("alternas"),
                fila.getString("tipo"),
                fila.getLong("bank_pack_id"));
    }

    private static PartidaFila partida(ResultSet fila, int numero) throws SQLException {
        return new PartidaFila(
                fila.getLong("partida_id"),
                fila.getString("partida_identidad"),
                fila.getString("partida_lote"),
                fila.getString("partida_voucher"),
                fila.getString("partida_autorizacion"),
                fila.getString("partida_autorizacion_normalizada"),
                fila.getObject("partida_fecha", LocalDate.class),
                fila.getBigDecimal("partida_valor"),
                fila.getString("partida_asiento"),
                fila.getString("partida_perfil"));
    }
}
