package com.veris.conciliacion.batch.persistencia.exportacion;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Lo que el reporte para el liquidador lee de un corte (OPA-083; AP-276), solo lectura: sus vales rechazados, sus
 * archivos y sus archivos rechazados. Solo datos del liquidador: nada de AX ni de caja.
 */
@Repository
public class ReporteBancoRepository {

    private final JdbcClient jdbc;

    public ReporteBancoRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Un vale que el liquidador rechazó, con las llaves como llegaron y su causal. */
    public record RechazoFila(
            String liquidacion,
            String lote,
            String voucher,
            String autorizacion,
            LocalDate fecha,
            BigDecimal valor,
            String causal,
            String archivo,
            Integer fila) {}

    /** Un archivo del liquidador que no se aceptó. */
    public record ArchivoRechazadoFila(String nombre, OffsetDateTime recibidoAt, String motivo) {}

    public List<RechazoFila> rechazos(long corteId) {
        return jdbc.sql("""
                        SELECT t.numero_liquidacion, coalesce(t.valores_originales->>'lote', t.lote) AS lote,
                               coalesce(t.valores_originales->>'voucher', t.voucher) AS voucher,
                               coalesce(t.valores_originales->>'autorizacion', t.autorizacion) AS autorizacion,
                               t.fecha_transaccion, t.valor_bruto, t.causal_rechazo, a.nombre_original, t.nro_linea
                        FROM transacciones_canonicas t JOIN archivos_ingestados a ON a.id = t.archivo_id
                        WHERE t.corte_id = :corte AND t.es_rechazo
                        ORDER BY t.id""")
                .param("corte", corteId)
                .query((fila, n) -> new RechazoFila(
                        fila.getString("numero_liquidacion"),
                        fila.getString("lote"),
                        fila.getString("voucher"),
                        fila.getString("autorizacion"),
                        fila.getObject("fecha_transaccion", LocalDate.class),
                        fila.getBigDecimal("valor_bruto"),
                        fila.getString("causal_rechazo"),
                        fila.getString("nombre_original"),
                        fila.getObject("nro_linea", Integer.class)))
                .list();
    }

    /** Los archivos de liquidación que se asignaron al corte, en orden. */
    public List<Long> liquidacionesDelCorte(long corteId) {
        return jdbc.sql("SELECT id FROM archivos_ingestados WHERE tipo = 'LIQUIDACION'"
                        + " AND CAST(metadatos->>'corte_id' AS bigint) = :corte ORDER BY id")
                .param("corte", corteId)
                .query(Long.class)
                .list();
    }

    /**
     * Los archivos de liquidación del banco que se rechazaron, recibidos entre dos días de Ecuador (el primero sin
     * incluir), salvo los que el pack deshabilita.
     */
    public List<ArchivoRechazadoFila> rechazadosEntre(
            long bancoId, LocalDate despuesDe, LocalDate hasta, String motivoExcluido) {
        return jdbc.sql("""
                        SELECT nombre_original, recibido_at, error_detalle FROM archivos_ingestados
                        WHERE tipo = 'LIQUIDACION' AND estado = 'RECHAZADO' AND banco_id = :banco
                          AND CAST(recibido_at AT TIME ZONE 'America/Guayaquil' AS date) > :despues
                          AND CAST(recibido_at AT TIME ZONE 'America/Guayaquil' AS date) <= :hasta
                          AND coalesce(error_detalle, '') NOT LIKE :excluido
                        ORDER BY recibido_at, id""")
                .param("banco", bancoId)
                .param("despues", despuesDe)
                .param("hasta", hasta)
                .param("excluido", motivoExcluido + "%")
                .query((fila, n) -> new ArchivoRechazadoFila(
                        fila.getString("nombre_original"),
                        fila.getObject("recibido_at", OffsetDateTime.class),
                        fila.getString("error_detalle")))
                .list();
    }
}
