package com.veris.conciliacion.batch.persistencia.cruce;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** {@code matches}, con JDBC y por lotes (DEC-031). Lo usa solo el servicio del cruce (R-06). */
@Repository
public class MatchRepository {

    /**
     * Un cruce que deja la corrida.
     *
     * @param debil si su nivel es débil: se guarda como {@code DEBIL} y no como {@code EXACTO}
     * @param regla el nivel del pack con que se obtuvo (CA-019-02)
     * @param propuesto si espera la confirmación de una persona ({@code PROPUESTO}); si no, nace {@code CONFIRMADO},
     *     que solo vale para un nivel exacto ({@code ck_match_confirmacion_humana}; D-3)
     */
    public record CruceNuevo(
            long transaccionId,
            long partidaErpId,
            String identidadHash,
            boolean debil,
            String regla,
            long bankPackId,
            long corridaId,
            boolean propuesto) {}

    /**
     * Un vale ya cruzado no se cruza otra vez ({@code ux_match_tx_vivo}): repetir el paso no duplica nada. Una identidad
     * ya cruzada con otro vale ({@code ux_match_cxc_vivo}) sí falla: no puede pasar, porque el universo las quita.
     */
    private static final String INSERTAR = """
            INSERT INTO matches (transaccion_id, partida_erp_id, identidad_hash, tipo, regla_aplicada, bank_pack_id,
                                 corrida_id, diferencia_valor, estado)
            VALUES (:transaccion, :partida, :identidad, :tipo, :regla, :pack, :corrida, 0, :estado)
            ON CONFLICT (transaccion_id) WHERE estado IN ('PROPUESTO','CONFIRMADO') DO NOTHING
            """;

    private final NamedParameterJdbcTemplate plantilla;
    private final JdbcClient jdbc;

    public MatchRepository(NamedParameterJdbcTemplate plantilla, JdbcClient jdbc) {
        this.plantilla = plantilla;
        this.jdbc = jdbc;
    }

    /** La cuenta por cobrar del cruce vivo de cada voucher, por voucher. */
    public Map<Long, Long> partidasVivas(List<Long> vouchers) {
        Map<Long, Long> partidas = new HashMap<>();
        if (vouchers.isEmpty()) {
            return partidas;
        }
        jdbc.sql("""
                        SELECT transaccion_id, partida_erp_id FROM matches
                        WHERE estado IN ('PROPUESTO','CONFIRMADO') AND transaccion_id IN (:vouchers)
                        """).param("vouchers", vouchers).query(fila -> {
            partidas.put(fila.getLong("transaccion_id"), fila.getLong("partida_erp_id"));
        });
        return partidas;
    }

    public void insertar(List<CruceNuevo> cruces) {
        SqlParameterSource[] lote = cruces.stream()
                .map(cruce -> new MapSqlParameterSource()
                        .addValue("transaccion", cruce.transaccionId())
                        .addValue("partida", cruce.partidaErpId())
                        .addValue("identidad", cruce.identidadHash())
                        .addValue("tipo", cruce.debil() ? "DEBIL" : "EXACTO")
                        .addValue("regla", cruce.regla())
                        .addValue("pack", cruce.bankPackId())
                        .addValue("corrida", cruce.corridaId())
                        .addValue("estado", cruce.propuesto() ? "PROPUESTO" : "CONFIRMADO"))
                .toArray(SqlParameterSource[]::new);
        plantilla.batchUpdate(INSERTAR, lote);
    }

    /**
     * Las identidades de una carga del reporte que tienen un cruce vivo con un vale de otros archivos: ya no pueden
     * cruzarse (DEC-006 p. 2 y 3). Las de los vales de estos archivos no cuentan, para que repetir un paso o una corrida
     * que falló dé el mismo resultado.
     *
     * <p>Solo mira las identidades de la carga: lo que devuelve no crece con el histórico de cruces (AP-261).
     */
    public Set<String> identidadesVivasFueraDe(long cargaId, List<Long> archivos) {
        return new HashSet<>(jdbc.sql("""
                        SELECT m.identidad_hash FROM partidas_abiertas_erp p
                        JOIN matches m ON m.identidad_hash = p.identidad_hash
                                      AND m.estado IN ('PROPUESTO','CONFIRMADO')
                        WHERE p.archivo_id = :carga
                          AND NOT EXISTS (SELECT 1 FROM transacciones_canonicas t
                                          WHERE t.id = m.transaccion_id AND t.archivo_id IN (:archivos))
                        """)
                .param("carga", cargaId)
                .param("archivos", archivos.isEmpty() ? List.of(-1L) : archivos)
                .query(String.class)
                .list());
    }

    /** El cruce vivo de cada voucher, por voucher. */
    public Map<Long, Long> matchesVivos(List<Long> vouchers) {
        Map<Long, Long> cruces = new HashMap<>();
        if (vouchers.isEmpty()) {
            return cruces;
        }
        jdbc.sql("""
                        SELECT transaccion_id, id FROM matches
                        WHERE estado IN ('PROPUESTO','CONFIRMADO') AND transaccion_id IN (:vouchers)
                        """).param("vouchers", vouchers).query(fila -> {
            cruces.put(fila.getLong("transaccion_id"), fila.getLong("id"));
        });
        return cruces;
    }

    /** Las identidades de una carga del reporte con un cruce vivo: un reproceso no puede volver a usarlas. */
    public Set<String> identidadesVivas(long cargaId) {
        return new HashSet<>(
                jdbc.sql("""
                        SELECT m.identidad_hash FROM partidas_abiertas_erp p
                        JOIN matches m ON m.identidad_hash = p.identidad_hash
                                      AND m.estado IN ('PROPUESTO','CONFIRMADO')
                        WHERE p.archivo_id = :carga
                        """).param("carga", cargaId).query(String.class).list());
    }

    /** La corrida de cada cruce, por cruce; los manuales no tienen. */
    public Map<Long, Long> corridasDe(List<Long> matches) {
        Map<Long, Long> corridas = new HashMap<>();
        if (matches.isEmpty()) {
            return corridas;
        }
        jdbc.sql("SELECT id, corrida_id FROM matches WHERE id IN (:matches) AND corrida_id IS NOT NULL")
                .param("matches", matches)
                .query(fila -> {
                    corridas.put(fila.getLong("id"), fila.getLong("corrida_id"));
                });
        return corridas;
    }

    /** El estado del cruce vivo de cada voucher que tiene uno: {@code PROPUESTO} o {@code CONFIRMADO}. */
    public Map<Long, String> estadosVivos(List<Long> vouchers) {
        Map<Long, String> estados = new HashMap<>();
        if (vouchers.isEmpty()) {
            return estados;
        }
        jdbc.sql("""
                        SELECT transaccion_id, estado FROM matches
                        WHERE estado IN ('PROPUESTO','CONFIRMADO') AND transaccion_id IN (:vouchers)
                        """).param("vouchers", vouchers).query(fila -> {
            estados.put(fila.getLong("transaccion_id"), fila.getString("estado"));
        });
        return estados;
    }
}
