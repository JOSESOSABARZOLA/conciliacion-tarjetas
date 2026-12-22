package com.veris.conciliacion.batch.persistencia.exportacion;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Los pagos del banco y las sumas de los vales con que se arma el asiento de cobro (OPA-092; AP-494), solo lectura. */
@Repository
public class AsientoDeCobroRepository {

    private final JdbcClient jdbc;

    public AsientoDeCobroRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** @param documento el {@code Documento} del estado de cuenta, tal como llegó; nulo si no lo trae */
    public record PagoFila(String documento, BigDecimal monto) {}

    /** Cuántos vales y cuánto suman. */
    public record Vales(long cantidad, BigDecimal monto) {}

    /**
     * Las sumas de los vales de las liquidaciones pagadas, sin los anulados.
     *
     * @param fechaMaxima la del más reciente de los que pagó el banco; nula si no hay ninguno
     * @param sinConciliar los que pagó el banco y no se conciliaron con las cuentas por cobrar
     * @param enEspera pagados después de la última conciliación: todavía no se han comparado con las cuentas por cobrar
     * @param rechazadosPorElLiquidador el banco no los pagó
     */
    public record SumasFila(
            LocalDate fechaMaxima,
            BigDecimal comision,
            BigDecimal retencionIva,
            BigDecimal retencionRenta,
            Vales conciliados,
            Vales sinConciliar,
            Vales enEspera,
            Vales rechazadosPorElLiquidador) {}

    /**
     * Los créditos del estado de cuenta con un cruce confirmado, cada uno una vez, en el orden de la hoja «Estado de
     * cuenta» del libro de cuadre.
     */
    public List<PagoFila> pagosConfirmados(long corteId) {
        return jdbc.sql("""
                        SELECT m.referencia_bancaria, m.valor
                        FROM partidas_estado_cuenta m
                        WHERE m.id IN (
                            SELECT p.partida_estado_cuenta_id
                            FROM cruces_bancarios c
                            JOIN cruce_bancario_partidas p ON p.cruce_bancario_id = c.id
                            JOIN cruce_bancario_liquidaciones cl ON cl.cruce_bancario_id = c.id
                            JOIN liquidaciones l ON l.id = cl.liquidacion_id
                            WHERE l.corte_id = :corte AND c.estado = 'CONFIRMADO' AND c.naturaleza = 'CREDITO')
                        ORDER BY m.fecha, m.id
                        """)
                .param("corte", corteId)
                .query((fila, n) -> new PagoFila(fila.getString("referencia_bancaria"), fila.getBigDecimal("valor")))
                .list();
    }

    public SumasFila sumas(long corteId) {
        return jdbc.sql("""
                        SELECT max(v.fecha_transaccion) FILTER (WHERE v.grupo <> 'RECHAZO') AS fecha_maxima,
                               coalesce(sum(v.comision) FILTER (WHERE v.grupo <> 'RECHAZO'), 0) AS comision,
                               coalesce(sum(v.iva) FILTER (WHERE v.grupo <> 'RECHAZO'), 0) AS iva,
                               coalesce(sum(v.renta) FILTER (WHERE v.grupo <> 'RECHAZO'), 0) AS renta,
                               count(*) FILTER (WHERE v.grupo = 'CONCILIADO') AS conciliado_n,
                               coalesce(sum(v.valor_bruto) FILTER (WHERE v.grupo = 'CONCILIADO'), 0) AS conciliado,
                               count(*) FILTER (WHERE v.grupo = 'SIN_CONCILIAR') AS sin_conciliar_n,
                               coalesce(sum(v.valor_bruto) FILTER (WHERE v.grupo = 'SIN_CONCILIAR'), 0) AS sin_conciliar,
                               count(*) FILTER (WHERE v.grupo = 'EN_ESPERA') AS en_espera_n,
                               coalesce(sum(v.valor_bruto) FILTER (WHERE v.grupo = 'EN_ESPERA'), 0) AS en_espera,
                               count(*) FILTER (WHERE v.grupo = 'RECHAZO') AS rechazo_n,
                               coalesce(sum(v.valor_bruto) FILTER (WHERE v.grupo = 'RECHAZO'), 0) AS rechazo
                        FROM (
                            SELECT t.fecha_transaccion, t.valor_bruto, r.comision, r.iva, r.renta,
                                   CASE WHEN t.es_rechazo THEN 'RECHAZO'
                                        WHEN t.estado IN ('CONCILIADA','EXPORTADA','CONTABILIZADA') THEN 'CONCILIADO'
                                        WHEN t.estado = 'NORMALIZADA' THEN 'EN_ESPERA'
                                        ELSE 'SIN_CONCILIAR' END AS grupo
                            FROM transacciones_canonicas t
                            JOIN liquidaciones l ON l.id = t.liquidacion_id
                            LEFT JOIN LATERAL (
                                SELECT sum(c.valor) FILTER (WHERE c.concepto = 'COMISION') AS comision,
                                       sum(c.valor) FILTER (WHERE c.concepto = 'IVA') AS iva,
                                       sum(c.valor) FILTER (WHERE c.concepto = 'RENTA') AS renta
                                FROM calculos c
                                WHERE c.transaccion_id = t.id AND c.vigente) r ON true
                            WHERE t.corte_id = :corte AND t.estado <> 'ANULADA'
                              AND l.estado IN ('CONCILIADA_BANCO','CERRADA')) v
                        """)
                .param("corte", corteId)
                .query((fila, n) -> new SumasFila(
                        fila.getObject("fecha_maxima", LocalDate.class),
                        fila.getBigDecimal("comision"),
                        fila.getBigDecimal("iva"),
                        fila.getBigDecimal("renta"),
                        vales(fila, "conciliado"),
                        vales(fila, "sin_conciliar"),
                        vales(fila, "en_espera"),
                        vales(fila, "rechazo")))
                .single();
    }

    private static Vales vales(ResultSet fila, String grupo) throws SQLException {
        return new Vales(fila.getLong(grupo + "_n"), fila.getBigDecimal(grupo));
    }
}
