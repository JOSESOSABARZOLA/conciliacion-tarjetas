package com.veris.conciliacion.batch.persistencia.estadocuenta;

import java.math.BigDecimal;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Lo que el libro de cuadre lee de los vales de un corte (OPA-084; AP-286), solo lectura: cada vale con su registro
 * original, su liquidación y los cálculos que el motor le hizo. Las sumas por liquidación no se leen aquí: son las de la
 * vista del estado de cuenta, para que el libro y el panel den las mismas cifras.
 */
@Repository
public class LibroDeCuadreRepository {

    private final JdbcClient jdbc;

    public LibroDeCuadreRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Un vale del corte.
     *
     * @param raw su registro original por columna, en JSON, sin las columnas con datos personales (AP-188)
     * @param marca la del archivo (DIN-08) o, si se reclasificó, la nueva, como en la lista de vales
     * @param numeroLiquidacion5d los 5 últimos dígitos de su liquidación (DIN-11); nulo si no tiene
     * @param comision el cálculo COMISION vigente; nulo si aún no tiene
     * @param iva el cálculo IVA vigente, la retención de IVA; nulo si aún no tiene
     * @param renta el cálculo RENTA vigente, la retención de renta; nulo si aún no tiene
     */
    public record ValeDelLibro(
            long id,
            long archivoId,
            Long liquidacionId,
            int fila,
            String raw,
            String estado,
            boolean esRechazo,
            String causal,
            String marca,
            String numeroLiquidacion5d,
            BigDecimal valorPago,
            BigDecimal comision,
            BigDecimal iva,
            BigDecimal renta) {}

    /** Los vales del corte sin los anulados, en el orden de sus archivos y sus filas. */
    public List<ValeDelLibro> valesDelCorte(long corteId) {
        return jdbc.sql("""
                        SELECT t.id, t.archivo_id, t.liquidacion_id, t.nro_linea, CAST(t.raw AS text) AS raw, t.estado, t.es_rechazo,
                               t.causal_rechazo, coalesce(t.marca_reclasificada, t.marca) AS marca,
                               l.numero_liquidacion_5d, t.valor_neto, r.comision, r.iva, r.renta
                        FROM transacciones_canonicas t
                        LEFT JOIN liquidaciones l ON l.id = t.liquidacion_id
                        LEFT JOIN LATERAL (
                            SELECT sum(c.valor) FILTER (WHERE c.concepto = 'COMISION') AS comision,
                                   sum(c.valor) FILTER (WHERE c.concepto = 'IVA') AS iva,
                                   sum(c.valor) FILTER (WHERE c.concepto = 'RENTA') AS renta
                            FROM calculos c
                            WHERE c.transaccion_id = t.id AND c.vigente) r ON true
                        WHERE t.corte_id = :corte AND t.estado <> 'ANULADA'
                        ORDER BY t.archivo_id, t.nro_linea
                        """)
                .param("corte", corteId)
                .query((fila, n) -> new ValeDelLibro(
                        fila.getLong("id"),
                        fila.getLong("archivo_id"),
                        fila.getObject("liquidacion_id", Long.class),
                        fila.getInt("nro_linea"),
                        fila.getString("raw"),
                        fila.getString("estado"),
                        fila.getBoolean("es_rechazo"),
                        fila.getString("causal_rechazo"),
                        fila.getString("marca"),
                        fila.getString("numero_liquidacion_5d"),
                        fila.getBigDecimal("valor_neto"),
                        fila.getBigDecimal("comision"),
                        fila.getBigDecimal("iva"),
                        fila.getBigDecimal("renta")))
                .list();
    }
}
