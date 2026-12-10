package com.veris.conciliacion.batch.persistencia.voucher;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** {@code liquidaciones}, con JDBC: se escriben por lotes desde el paso de normalización (DEC-031). */
@Repository
public class LiquidacionRepository {

    /** Una liquidación nueva, con sus totales. */
    public record NuevaLiquidacion(
            long bancoId,
            long archivoId,
            long corteId,
            String numeroLiquidacion,
            String marca,
            LocalDate fechaCorte,
            BigDecimal totalBruto,
            BigDecimal totalComision,
            BigDecimal totalIva,
            BigDecimal totalRenta,
            BigDecimal totalNeto,
            LocalDate fechaPagoTeorica) {}

    /** Una liquidación ya registrada: su id y el archivo del que salió. */
    public record LiquidacionExistente(long id, long archivoId) {}

    private final JdbcClient jdbc;

    public LiquidacionRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Inserta la liquidación si no hay otra con el mismo banco, número y marca ({@code ux_liq_numero}).
     *
     * @return su id, o vacío si ya existía
     */
    public Optional<Long> insertarSiNoExiste(NuevaLiquidacion liquidacion) {
        return jdbc.sql("""
                        INSERT INTO liquidaciones (banco_id, archivo_id, corte_id, numero_liquidacion, marca, fecha_corte,
                                                   fecha_pago_teorica, total_bruto, total_comision, total_iva,
                                                   total_renta, total_neto, estado)
                        VALUES (:banco, :archivo, :corte, :numero, :marca, :fecha,
                                :pagoTeorica, :bruto, :comision, :iva, :renta, :neto, 'ABIERTA')
                        ON CONFLICT DO NOTHING
                        RETURNING id
                        """)
                .param("banco", liquidacion.bancoId())
                .param("archivo", liquidacion.archivoId())
                .param("corte", liquidacion.corteId())
                .param("numero", liquidacion.numeroLiquidacion())
                .param("marca", liquidacion.marca())
                .param("fecha", liquidacion.fechaCorte())
                .param("pagoTeorica", liquidacion.fechaPagoTeorica())
                .param("bruto", liquidacion.totalBruto())
                .param("comision", liquidacion.totalComision())
                .param("iva", liquidacion.totalIva())
                .param("renta", liquidacion.totalRenta())
                .param("neto", liquidacion.totalNeto())
                .query(Long.class)
                .optional();
    }

    /** Una liquidación de un corte, con su número y su fecha de corte. */
    public record LiquidacionDelCorte(String numeroLiquidacion, LocalDate fechaCorte) {}

    public List<LiquidacionDelCorte> delCorte(long corteId) {
        return jdbc.sql("SELECT numero_liquidacion, fecha_corte FROM liquidaciones WHERE corte_id = :corte"
                        + " ORDER BY fecha_corte, numero_liquidacion")
                .param("corte", corteId)
                .query((fila, n) -> new LiquidacionDelCorte(
                        fila.getString("numero_liquidacion"), fila.getObject("fecha_corte", LocalDate.class)))
                .list();
    }

    public Optional<LiquidacionExistente> buscar(long bancoId, String numeroLiquidacion, String marca) {
        return jdbc.sql("""
                        SELECT id, archivo_id FROM liquidaciones
                        WHERE banco_id = :banco AND numero_liquidacion IS NOT DISTINCT FROM CAST(:numero AS TEXT)
                          AND marca IS NOT DISTINCT FROM CAST(:marca AS TEXT) AND estado <> 'ANULADA'
                        """)
                .param("banco", bancoId)
                .param("numero", numeroLiquidacion)
                .param("marca", marca)
                .query((fila, n) -> new LiquidacionExistente(fila.getLong("id"), fila.getLong("archivo_id")))
                .optional();
    }

    /**
     * Una liquidación del corte con lo que necesita su conciliación contra el estado de cuenta (AP-226), y la fecha de
     * pago que declara su archivo (AP-285).
     */
    public record LiquidacionParaBanco(
            long id,
            long bancoId,
            String numeroLiquidacion,
            String numeroLiquidacion5d,
            LocalDate fechaCorte,
            LocalDate fechaPagoReal,
            LocalDate fechaPagoTeorica,
            String estado) {}

    public List<LiquidacionParaBanco> paraBanco(long corteId) {
        return jdbc.sql("""
                        SELECT id, banco_id, numero_liquidacion, numero_liquidacion_5d, fecha_corte, fecha_pago_real,
                               fecha_pago_teorica, estado
                        FROM liquidaciones WHERE corte_id = :corte AND estado <> 'ANULADA'
                        ORDER BY numero_liquidacion NULLS LAST, id
                        """)
                .param("corte", corteId)
                .query((fila, n) -> new LiquidacionParaBanco(
                        fila.getLong("id"),
                        fila.getLong("banco_id"),
                        fila.getString("numero_liquidacion"),
                        fila.getString("numero_liquidacion_5d"),
                        fila.getObject("fecha_corte", LocalDate.class),
                        fila.getObject("fecha_pago_real", LocalDate.class),
                        fila.getObject("fecha_pago_teorica", LocalDate.class),
                        fila.getString("estado")))
                .list();
    }

    /** @return si quedó conciliada con el banco, con la fecha de pago real de su acreditación (DIN-13) */
    public boolean conciliarConBanco(long id, LocalDate fechaPagoReal) {
        return jdbc.sql("""
                        UPDATE liquidaciones SET estado = 'CONCILIADA_BANCO', fecha_pago_real = :fecha
                        WHERE id = :id AND estado = 'ABIERTA'
                        """).param("id", id).param("fecha", fechaPagoReal).update() == 1;
    }

    /** Las liquidaciones abiertas de archivos anulados quedan anuladas (AP-321). */
    public int anularDeArchivos(List<Long> archivos) {
        return jdbc.sql(
                        "UPDATE liquidaciones SET estado = 'ANULADA' WHERE archivo_id IN (:archivos) AND estado = 'ABIERTA'")
                .param("archivos", archivos)
                .update();
    }

    /** Si alguna liquidación de esos archivos ya está conciliada con el banco o cerrada. */
    public boolean algunaConciliadaConBanco(List<Long> archivos) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM liquidaciones WHERE archivo_id IN (:archivos)"
                        + " AND estado IN ('CONCILIADA_BANCO','CERRADA'))")
                .param("archivos", archivos)
                .query(Boolean.class)
                .single();
    }

    public Optional<Long> corteDe(long liquidacionId) {
        return jdbc.sql("SELECT corte_id FROM liquidaciones WHERE id = :id")
                .param("id", liquidacionId)
                .query(Long.class)
                .optional();
    }
}
