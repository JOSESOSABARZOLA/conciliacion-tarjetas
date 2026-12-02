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
            BigDecimal totalNeto) {}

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
                                                   total_bruto, total_comision, total_iva, total_renta, total_neto, estado)
                        VALUES (:banco, :archivo, :corte, :numero, :marca, :fecha,
                                :bruto, :comision, :iva, :renta, :neto, 'ABIERTA')
                        ON CONFLICT DO NOTHING
                        RETURNING id
                        """)
                .param("banco", liquidacion.bancoId())
                .param("archivo", liquidacion.archivoId())
                .param("corte", liquidacion.corteId())
                .param("numero", liquidacion.numeroLiquidacion())
                .param("marca", liquidacion.marca())
                .param("fecha", liquidacion.fechaCorte())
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
                          AND marca IS NOT DISTINCT FROM CAST(:marca AS TEXT)
                        """)
                .param("banco", bancoId)
                .param("numero", numeroLiquidacion)
                .param("marca", marca)
                .query((fila, n) -> new LiquidacionExistente(fila.getLong("id"), fila.getLong("archivo_id")))
                .optional();
    }
}
