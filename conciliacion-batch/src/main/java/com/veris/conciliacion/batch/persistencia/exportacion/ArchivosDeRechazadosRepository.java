package com.veris.conciliacion.batch.persistencia.exportacion;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Lo que quedó sin conciliar de un corte y de la carga de cuentas por cobrar de su corrida (AP-401), solo lectura. Cada
 * recuento sale de su propia consulta, para que los controles comparen dos cuentas distintas.
 */
@Repository
public class ArchivosDeRechazadosRepository {

    /** Los estados del Excel de lo conciliado: un vale está en ese archivo o en el de rechazados, nunca en los dos. */
    private static final String CONCILIADOS = "('CONCILIADA','EXPORTADA','CONTABILIZADA')";

    /**
     * Una cuenta por cobrar está conciliada si su línea tiene un cruce confirmado, o si lo tiene la misma partida en otra
     * carga (DEC-006). Otra línea de la misma carga con su misma identidad no la concilia.
     */
    private static final String CON_CRUCE_CONFIRMADO = """
            EXISTS (
                SELECT 1 FROM matches m JOIN partidas_abiertas_erp cruzada ON cruzada.id = m.partida_erp_id
                WHERE m.estado = 'CONFIRMADO' AND m.identidad_hash = p.identidad_hash
                  AND (cruzada.id = p.id OR cruzada.archivo_id <> p.archivo_id))""";

    private final JdbcClient jdbc;

    public ArchivosDeRechazadosRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record Recuento(long cantidad, BigDecimal monto) {}

    /**
     * Un vale del corte que no se concilió ni espera al banco.
     *
     * @param fechaPago la real de su liquidación o, si no la tiene, la teórica
     * @param comision la que descontó el liquidador, la retención de IVA y la de renta son las de su archivo
     * @param conCruceConfirmado no debería tenerlo: lo mira el control
     */
    public record ValeSinConciliarFila(
            long id,
            String lote,
            String voucher,
            String marca,
            BigDecimal valor,
            String liquidacion5d,
            LocalDate fecha,
            LocalDate fechaPago,
            BigDecimal neto,
            BigDecimal comision,
            BigDecimal retencionIva,
            BigDecimal retencionRenta,
            String estado,
            boolean esRechazo,
            String causal,
            boolean incumpleFormulas,
            boolean conCruceConfirmado) {}

    /** Un vale que espera al banco: solo sus llaves. */
    public record ValeEnEsperaFila(String lote, String voucher) {}

    /** Una cuenta por cobrar de una carga, sin las columnas con datos personales. */
    public record CuentaPorCobrarFila(
            long id,
            int linea,
            String lote,
            String voucher,
            String asiento,
            String perfil,
            String monedaImporte,
            LocalDate fechaVencimiento,
            String departamento,
            BigDecimal valor,
            String formaPago,
            String cuenta,
            LocalDate fechaRegistro,
            String fecha) {}

    /**
     * Una cuenta por cobrar con un cruce confirmado con un vale del corte.
     *
     * @param cargaId la carga de la que es la línea que se cruzó: puede ser anterior a la de la última corrida
     * @param otraAutorizacion si la autorización del vale no es la de la cuenta por cobrar (AP-542)
     */
    public record CuentaConciliadaFila(
            CuentaPorCobrarFila cuenta,
            long cargaId,
            long valeId,
            String loteDelVale,
            String voucherDelVale,
            BigDecimal valorDelVale,
            String liquidacion5d,
            String tipo,
            String regla,
            boolean otraAutorizacion) {}

    private static final String COLUMNAS_DE_LA_CUENTA = """
            p.id, p.nro_linea, p.lote, p.voucher, p.asiento_erp, p.perfil_contable,
            p.raw->>'Moneda del importe' AS moneda_importe, p.fecha_vencimiento, p.departamento,
            p.valor, p.forma_pago, p.cuenta_ruc_liquidador, p.fecha, p.raw->>'Fecha' AS fecha_original""";

    /** La carga de cuentas por cobrar que selló la corrida. */
    public long cargaDeLaCorrida(long corridaId) {
        return jdbc.sql("SELECT carga_reporte_id FROM corridas WHERE id = :corrida")
                .param("corrida", corridaId)
                .query(Long.class)
                .single();
    }

    /** Todos los vales del corte, sin los anulados. */
    public Recuento valesDelCorte(long corteId) {
        return recuento("corte_id = :de AND estado <> 'ANULADA'", corteId);
    }

    public Recuento valesConciliados(long corteId) {
        return recuento("corte_id = :de AND estado IN " + CONCILIADOS, corteId);
    }

    public Recuento valesEnEspera(long corteId) {
        return recuento("corte_id = :de AND estado = 'NORMALIZADA'", corteId);
    }

    private Recuento recuento(String condicion, long de) {
        return jdbc.sql("SELECT count(*) AS cantidad, coalesce(sum(valor_bruto), 0) AS monto"
                        + " FROM transacciones_canonicas WHERE " + condicion)
                .param("de", de)
                .query((fila, n) -> new Recuento(fila.getLong("cantidad"), fila.getBigDecimal("monto")))
                .single();
    }

    public List<ValeEnEsperaFila> enEspera(long corteId) {
        return jdbc.sql("SELECT lote, voucher FROM transacciones_canonicas"
                        + " WHERE corte_id = :corte AND estado = 'NORMALIZADA' ORDER BY id")
                .param("corte", corteId)
                .query((fila, n) -> new ValeEnEsperaFila(fila.getString("lote"), fila.getString("voucher")))
                .list();
    }

    /** Los vales del corte sin conciliar, en el orden de sus archivos y sus filas. */
    public List<ValeSinConciliarFila> valesSinConciliar(long corteId) {
        return jdbc.sql("""
                        SELECT t.id, t.lote, t.voucher, coalesce(t.marca_reclasificada, t.marca) AS marca, t.valor_bruto,
                               l.numero_liquidacion_5d, t.fecha_transaccion,
                               coalesce(l.fecha_pago_real, l.fecha_pago_teorica) AS fecha_pago,
                               t.valor_neto, r.comision, r.iva, r.renta, t.estado, t.es_rechazo, t.causal_rechazo,
                               EXISTS (SELECT 1 FROM errores_conciliacion e
                                       WHERE e.transaccion_id = t.id AND e.motivo = 'FORMULA_INCUMPLIDA') AS formula,
                               EXISTS (SELECT 1 FROM matches m
                                       WHERE m.transaccion_id = t.id AND m.estado = 'CONFIRMADO') AS con_cruce
                        FROM transacciones_canonicas t
                        LEFT JOIN liquidaciones l ON l.id = t.liquidacion_id
                        LEFT JOIN LATERAL (
                            SELECT sum(c.valor) FILTER (WHERE c.concepto = 'COMISION') AS comision,
                                   sum(c.valor) FILTER (WHERE c.concepto = 'IVA') AS iva,
                                   sum(c.valor) FILTER (WHERE c.concepto = 'RENTA') AS renta
                            FROM calculos c
                            WHERE c.transaccion_id = t.id AND c.vigente) r ON true
                        WHERE t.corte_id = :corte AND t.estado NOT IN ('ANULADA','NORMALIZADA')
                          AND t.estado NOT IN\s""" + CONCILIADOS + """

                        ORDER BY t.archivo_id, t.nro_linea
                        """)
                .param("corte", corteId)
                .query((fila, n) -> new ValeSinConciliarFila(
                        fila.getLong("id"),
                        fila.getString("lote"),
                        fila.getString("voucher"),
                        fila.getString("marca"),
                        fila.getBigDecimal("valor_bruto"),
                        fila.getString("numero_liquidacion_5d"),
                        fila.getObject("fecha_transaccion", LocalDate.class),
                        fila.getObject("fecha_pago", LocalDate.class),
                        fila.getBigDecimal("valor_neto"),
                        fila.getBigDecimal("comision"),
                        fila.getBigDecimal("iva"),
                        fila.getBigDecimal("renta"),
                        fila.getString("estado"),
                        fila.getBoolean("es_rechazo"),
                        fila.getString("causal_rechazo"),
                        fila.getBoolean("formula"),
                        fila.getBoolean("con_cruce")))
                .list();
    }

    /** Todas las cuentas por cobrar de la carga. */
    public Recuento cuentasDeLaCarga(long cargaId) {
        return recuentoDeCuentas("true", cargaId);
    }

    public Recuento cuentasConciliadas(long cargaId) {
        return recuentoDeCuentas(CON_CRUCE_CONFIRMADO, cargaId);
    }

    private Recuento recuentoDeCuentas(String condicion, long cargaId) {
        return jdbc.sql("SELECT count(*) AS cantidad, coalesce(sum(p.valor), 0) AS monto"
                        + " FROM partidas_abiertas_erp p WHERE p.archivo_id = :carga AND " + condicion)
                .param("carga", cargaId)
                .query((fila, n) -> new Recuento(fila.getLong("cantidad"), fila.getBigDecimal("monto")))
                .single();
    }

    /** Las cuentas por cobrar de la carga sin conciliar, en el orden del archivo. */
    public List<CuentaPorCobrarFila> cuentasSinConciliar(long cargaId) {
        return jdbc.sql("SELECT " + COLUMNAS_DE_LA_CUENTA + """

                        FROM partidas_abiertas_erp p
                        WHERE p.archivo_id = :carga AND NOT\s""" + CON_CRUCE_CONFIRMADO + """

                        ORDER BY p.nro_linea
                        """)
                .param("carga", cargaId)
                .query((fila, n) -> cuenta(fila))
                .list();
    }

    /** Las cuentas por cobrar con un cruce confirmado con un vale del corte, en el orden del archivo de AX (AP-492). */
    public List<CuentaConciliadaFila> cuentasConciliadasDelCorte(long corteId) {
        return jdbc.sql("SELECT " + COLUMNAS_DE_LA_CUENTA + """
                               , p.archivo_id, t.id AS vale_id, t.lote AS lote_vale, t.voucher AS voucher_vale,
                               t.valor_bruto, l.numero_liquidacion_5d, m.tipo, m.regla_aplicada,
                               t.autorizacion IS DISTINCT FROM p.autorizacion AS otra_autorizacion
                        FROM matches m
                        JOIN transacciones_canonicas t ON t.id = m.transaccion_id
                        JOIN partidas_abiertas_erp p ON p.id = m.partida_erp_id
                        LEFT JOIN liquidaciones l ON l.id = t.liquidacion_id
                        WHERE t.corte_id = :corte AND m.estado = 'CONFIRMADO' AND t.estado <> 'ANULADA'
                        ORDER BY p.archivo_id, p.nro_linea
                        """)
                .param("corte", corteId)
                .query((fila, n) -> new CuentaConciliadaFila(
                        cuenta(fila),
                        fila.getLong("archivo_id"),
                        fila.getLong("vale_id"),
                        fila.getString("lote_vale"),
                        fila.getString("voucher_vale"),
                        fila.getBigDecimal("valor_bruto"),
                        fila.getString("numero_liquidacion_5d"),
                        fila.getString("tipo"),
                        fila.getString("regla_aplicada"),
                        fila.getBoolean("otra_autorizacion")))
                .list();
    }

    private static CuentaPorCobrarFila cuenta(ResultSet fila) throws SQLException {
        return new CuentaPorCobrarFila(
                fila.getLong("id"),
                fila.getInt("nro_linea"),
                fila.getString("lote"),
                fila.getString("voucher"),
                fila.getString("asiento_erp"),
                fila.getString("perfil_contable"),
                fila.getString("moneda_importe"),
                fila.getObject("fecha_vencimiento", LocalDate.class),
                fila.getString("departamento"),
                fila.getBigDecimal("valor"),
                fila.getString("forma_pago"),
                fila.getString("cuenta_ruc_liquidador"),
                fila.getObject("fecha", LocalDate.class),
                fila.getString("fecha_original"));
    }
}
