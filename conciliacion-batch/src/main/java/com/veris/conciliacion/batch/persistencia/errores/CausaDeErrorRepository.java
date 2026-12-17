package com.veris.conciliacion.batch.persistencia.errores;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Lo que hace falta para decir por qué un vale no se concilió (AP-405), solo lectura: los vales del corte sin conciliar y
 * las cuentas por cobrar libres de sus lotes. Es un modelo de lectura de la bandeja, como el del rastro (AP-276).
 */
@Repository
public class CausaDeErrorRepository {

    /** Cuántos lotes van en cada consulta: el controlador de PostgreSQL admite 32.767 parámetros por sentencia. */
    private static final int LOTES_POR_CONSULTA = 1_000;

    private final JdbcClient jdbc;

    public CausaDeErrorRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Un vale o una cuenta por cobrar, con sus llaves normalizadas. El asiento solo lo tiene la cuenta por cobrar. */
    public record RegistroFila(
            long id,
            String lote,
            String voucher,
            String autorizacion,
            LocalDate fecha,
            BigDecimal valor,
            String asiento) {}

    /** La carga de cuentas por cobrar de la última conciliación o reproceso completados del corte. */
    public Optional<Long> cargaDeLaUltimaConciliacion(long corteId) {
        return jdbc.sql("""
                        SELECT carga_reporte_id FROM corridas
                        WHERE corte_id = :corte AND estado = 'COMPLETADA' AND tipo <> 'PREPARACION'
                          AND carga_reporte_id IS NOT NULL
                        ORDER BY id DESC LIMIT 1""").param("corte", corteId).query(Long.class).optional();
    }

    /**
     * Los vales del corte que entraron en el cruce y siguen sin conciliar: los mismos que compara el archivo de rechazados
     * del banco (AP-401), sin los que rechazó el liquidador ni los que no cumplen las fórmulas.
     */
    public List<RegistroFila> valesSinConciliar(long corteId) {
        return jdbc.sql("""
                        SELECT t.id, t.lote, t.voucher, t.autorizacion, t.fecha_transaccion AS fecha,
                               t.valor_bruto AS valor, NULL AS asiento
                        FROM transacciones_canonicas t
                        WHERE t.corte_id = :corte
                          AND t.estado IN ('NO_CUADRADA','PROPUESTA_DEBIL','PENDIENTE_LEGITIMA','SOBRANTE','RECHAZADA')
                          AND NOT t.es_rechazo
                          AND NOT EXISTS (SELECT 1 FROM errores_conciliacion e
                                          WHERE e.transaccion_id = t.id AND e.motivo = 'FORMULA_INCUMPLIDA')
                        ORDER BY t.id""")
                .param("corte", corteId)
                .query((fila, n) -> registro(fila))
                .list();
    }

    /**
     * Las cuentas por cobrar de la carga con esos lotes que no están cruzadas, en el orden del archivo. Una con un cruce
     * propuesto tampoco está libre: espera a una persona.
     */
    public List<RegistroFila> cuentasLibres(long cargaId, List<String> lotes) {
        List<RegistroFila> cuentas = new ArrayList<>();
        for (int desde = 0; desde < lotes.size(); desde += LOTES_POR_CONSULTA) {
            cuentas.addAll(jdbc.sql("""
                            SELECT p.id, p.lote, p.voucher, p.autorizacion, p.fecha, p.valor, p.asiento_erp AS asiento
                            FROM partidas_abiertas_erp p
                            WHERE p.archivo_id = :carga AND p.lote IN (:lotes)
                              AND NOT EXISTS (
                                  SELECT 1 FROM matches m JOIN partidas_abiertas_erp cruzada ON cruzada.id = m.partida_erp_id
                                  WHERE m.estado IN ('PROPUESTO','CONFIRMADO') AND m.identidad_hash = p.identidad_hash
                                    AND (cruzada.id = p.id OR cruzada.archivo_id <> p.archivo_id))
                            ORDER BY p.nro_linea""")
                    .param("carga", cargaId)
                    .param("lotes", lotes.subList(desde, Math.min(desde + LOTES_POR_CONSULTA, lotes.size())))
                    .query((fila, n) -> registro(fila))
                    .list());
        }
        return cuentas;
    }

    private static RegistroFila registro(ResultSet fila) throws SQLException {
        return new RegistroFila(
                fila.getLong("id"),
                fila.getString("lote"),
                fila.getString("voucher"),
                fila.getString("autorizacion"),
                fila.getObject("fecha", LocalDate.class),
                fila.getBigDecimal("valor"),
                fila.getString("asiento"));
    }
}
