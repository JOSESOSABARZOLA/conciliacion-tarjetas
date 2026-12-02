package com.veris.conciliacion.batch.persistencia.calculo;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Repository;

/** {@code calculos}, con JDBC y por lotes (DEC-031). Lo usa solo el servicio de cálculo (R-06). */
@Repository
public class CalculoRepository {

    /** Cuántos vales se consultan a la vez, lejos del límite de parámetros de PostgreSQL. */
    private static final int BLOQUE_DE_CONSULTA = 1000;

    /** Un cálculo de un vale, sin tasa: el liquidador lo trae en su archivo (AP-191, decisión 5). */
    public record CalculoNuevo(
            long transaccionId,
            Long liquidacionId,
            String concepto,
            BigDecimal base,
            BigDecimal valor,
            long bankPackId,
            long corridaId,
            String regla) {}

    /** Un vale ya tiene su cálculo vigente de cada concepto ({@code ux_calc_tx_vigente}): repetir no duplica. */
    private static final String INSERTAR = """
            INSERT INTO calculos (transaccion_id, liquidacion_id, concepto, base, tasa, valor, bank_pack_id, corrida_id,
                                  regla)
            VALUES (:transaccion, :liquidacion, :concepto, :base, NULL, :valor, :pack, :corrida, :regla)
            ON CONFLICT (transaccion_id, concepto) WHERE vigente AND transaccion_id IS NOT NULL DO NOTHING
            """;

    private final NamedParameterJdbcTemplate plantilla;

    public CalculoRepository(NamedParameterJdbcTemplate plantilla) {
        this.plantilla = plantilla;
    }

    public void insertar(List<CalculoNuevo> calculos) {
        SqlParameterSource[] lote = calculos.stream()
                .map(calculo -> new MapSqlParameterSource()
                        .addValue("transaccion", calculo.transaccionId())
                        .addValue("liquidacion", calculo.liquidacionId())
                        .addValue("concepto", calculo.concepto())
                        .addValue("base", calculo.base())
                        .addValue("valor", calculo.valor())
                        .addValue("pack", calculo.bankPackId())
                        .addValue("corrida", calculo.corridaId())
                        .addValue("regla", calculo.regla()))
                .toArray(SqlParameterSource[]::new);
        plantilla.batchUpdate(INSERTAR, lote);
    }

    /** La suma vigente de cada concepto en una corrida. */
    public Map<String, BigDecimal> totalesPorConcepto(long corridaId) {
        Map<String, BigDecimal> totales = new LinkedHashMap<>();
        plantilla.query(
                "SELECT concepto, sum(valor) AS total FROM calculos WHERE corrida_id = :corrida AND vigente"
                        + " GROUP BY concepto ORDER BY concepto",
                new MapSqlParameterSource("corrida", corridaId),
                (RowCallbackHandler) fila -> totales.put(fila.getString("concepto"), fila.getBigDecimal("total")));
        return totales;
    }

    /** El valor vigente de un concepto en cada vale que lo tiene; los demás no aparecen. */
    public Map<Long, BigDecimal> vigentesDe(Collection<Long> transacciones, String concepto) {
        Map<Long, BigDecimal> valores = new HashMap<>();
        if (transacciones.isEmpty()) {
            return valores;
        }
        List<Long> todas = List.copyOf(transacciones);
        for (int desde = 0; desde < todas.size(); desde += BLOQUE_DE_CONSULTA) {
            plantilla.query(
                    "SELECT transaccion_id, valor FROM calculos WHERE transaccion_id IN (:transacciones)"
                            + " AND concepto = :concepto AND vigente",
                    new MapSqlParameterSource(
                                    "transacciones",
                                    todas.subList(desde, Math.min(desde + BLOQUE_DE_CONSULTA, todas.size())))
                            .addValue("concepto", concepto),
                    (RowCallbackHandler)
                            fila -> valores.put(fila.getLong("transaccion_id"), fila.getBigDecimal("valor")));
        }
        return valores;
    }
}
