package com.veris.conciliacion.batch.persistencia.exportacion;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Los vales que lleva la plantilla de un corte (OPA-090; AP-403), solo lectura. */
@Repository
public class PlantillaRepository {

    private final JdbcClient jdbc;

    public PlantillaRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Un vale de una liquidación pagada.
     *
     * @param marca la del archivo o, si se reclasificó, la nueva, como en la lista de vales
     * @param fechaPago la del estado de cuenta, no la que anuncia el liquidador
     * @param comision la que descontó el liquidador; con las retenciones, los cálculos vigentes del motor
     */
    public record ValePagadoFila(
            String lote,
            String voucher,
            String marca,
            String liquidacion5d,
            LocalDate fecha,
            LocalDate fechaPago,
            String autorizacion,
            BigDecimal valorPago,
            BigDecimal comision,
            BigDecimal retencionIva,
            BigDecimal retencionRenta) {}

    /**
     * Los vales del corte cuya liquidación ya pagó el banco, en el orden de sus archivos y sus filas. Sin los anulados ni
     * los rechazados por el liquidador; con los que no cumplen las fórmulas, porque el banco los pagó.
     */
    public List<ValePagadoFila> valesPagados(long corteId) {
        return jdbc.sql("""
                        SELECT t.lote, t.voucher, coalesce(t.marca_reclasificada, t.marca) AS marca,
                               l.numero_liquidacion_5d, t.fecha_transaccion, l.fecha_pago_real, t.autorizacion,
                               t.valor_neto, r.comision, r.iva, r.renta
                        FROM transacciones_canonicas t
                        JOIN liquidaciones l ON l.id = t.liquidacion_id
                        LEFT JOIN LATERAL (
                            SELECT sum(c.valor) FILTER (WHERE c.concepto = 'COMISION') AS comision,
                                   sum(c.valor) FILTER (WHERE c.concepto = 'IVA') AS iva,
                                   sum(c.valor) FILTER (WHERE c.concepto = 'RENTA') AS renta
                            FROM calculos c
                            WHERE c.transaccion_id = t.id AND c.vigente) r ON true
                        WHERE t.corte_id = :corte AND t.estado <> 'ANULADA' AND NOT t.es_rechazo
                          AND l.estado IN ('CONCILIADA_BANCO','CERRADA')
                        ORDER BY t.archivo_id, t.nro_linea
                        """)
                .param("corte", corteId)
                .query((fila, n) -> new ValePagadoFila(
                        fila.getString("lote"),
                        fila.getString("voucher"),
                        fila.getString("marca"),
                        fila.getString("numero_liquidacion_5d"),
                        fila.getObject("fecha_transaccion", LocalDate.class),
                        fila.getObject("fecha_pago_real", LocalDate.class),
                        fila.getString("autorizacion"),
                        fila.getBigDecimal("valor_neto"),
                        fila.getBigDecimal("comision"),
                        fila.getBigDecimal("iva"),
                        fila.getBigDecimal("renta")))
                .list();
    }
}
