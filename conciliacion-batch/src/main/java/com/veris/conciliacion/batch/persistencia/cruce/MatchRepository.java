package com.veris.conciliacion.batch.persistencia.cruce;

import com.veris.conciliacion.batch.persistencia.compartido.ListaDeIds;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
     * Un vale ya cruzado no se cruza otra vez ({@code ux_match_tx_vivo}): repetir el paso no duplica nada. Tampoco el
     * conciliado con las varias líneas de su partida, que el índice no cubre (AP-364; V010): lo cubre el {@code NOT
     * EXISTS}. Una identidad ya cruzada con otro vale ({@code ux_match_cxc_vivo}) sí falla: no puede pasar, porque el
     * universo las quita.
     */
    private static final String INSERTAR = """
            INSERT INTO matches (transaccion_id, partida_erp_id, identidad_hash, tipo, regla_aplicada, bank_pack_id,
                                 corrida_id, diferencia_valor, estado)
            SELECT :transaccion, :partida, :identidad, :tipo, :regla, :pack, :corrida, 0, :estado
            WHERE NOT EXISTS (SELECT 1 FROM matches vivo WHERE vivo.transaccion_id = :transaccion
                              AND vivo.estado IN ('PROPUESTO','CONFIRMADO'))
            ON CONFLICT (transaccion_id) WHERE estado IN ('PROPUESTO','CONFIRMADO') AND NOT varias_lineas DO NOTHING
            """;

    private final NamedParameterJdbcTemplate plantilla;
    private final JdbcClient jdbc;

    public MatchRepository(NamedParameterJdbcTemplate plantilla, JdbcClient jdbc) {
        this.plantilla = plantilla;
        this.jdbc = jdbc;
    }

    /** Los vales, de entre estos, cuyo cruce vivo se registró con esta regla. */
    public Set<Long> conRegla(List<Long> vouchers, String regla) {
        Set<Long> vales = new HashSet<>();
        if (vouchers.isEmpty()) {
            return vales;
        }
        jdbc.sql("""
                        SELECT transaccion_id FROM matches
                        WHERE estado IN ('PROPUESTO','CONFIRMADO') AND regla_aplicada = :regla
                          AND transaccion_id = ANY(CAST(:vouchers AS bigint[]))
                        """)
                .param("regla", regla)
                .param("vouchers", ListaDeIds.comoArreglo(vouchers))
                .query(fila -> {
                    vales.add(fila.getLong("transaccion_id"));
                });
        return vales;
    }

    /**
     * Las cuentas por cobrar de los cruces vivos de cada voucher, por voucher y en orden de id: una, o las varias líneas
     * de una partida en varias líneas (AP-364).
     */
    public Map<Long, List<Long>> partidasVivas(List<Long> vouchers) {
        Map<Long, List<Long>> partidas = new HashMap<>();
        if (vouchers.isEmpty()) {
            return partidas;
        }
        jdbc.sql("""
                        SELECT transaccion_id, partida_erp_id FROM matches
                        WHERE estado IN ('PROPUESTO','CONFIRMADO') AND transaccion_id = ANY(CAST(:vouchers AS bigint[]))
                        ORDER BY transaccion_id, id
                        """).param("vouchers", ListaDeIds.comoArreglo(vouchers)).query(fila -> {
            partidas.computeIfAbsent(fila.getLong("transaccion_id"), vale -> new ArrayList<>())
                    .add(fila.getLong("partida_erp_id"));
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
     * Las identidades de una carga del reporte que tienen un cruce vivo de otra corrida, o manual: ya no pueden cruzarse
     * (DEC-006 p. 2 y 3). Las de esta corrida no cuentan, para que {@code CLASIFICAR} vea lo mismo que {@code CRUZAR}
     * (AP-293).
     *
     * <p>Solo mira las identidades de la carga: lo que devuelve no crece con el histórico de cruces (AP-261).
     */
    public Set<String> identidadesVivasDeOtrasCorridas(long cargaId, long corridaId) {
        return new HashSet<>(jdbc.sql("""
                        SELECT m.identidad_hash FROM partidas_abiertas_erp p
                        JOIN matches m ON m.identidad_hash = p.identidad_hash
                                      AND m.estado IN ('PROPUESTO','CONFIRMADO')
                        WHERE p.archivo_id = :carga AND m.corrida_id IS DISTINCT FROM :corrida
                        """)
                .param("carga", cargaId)
                .param("corrida", corridaId)
                .query(String.class)
                .list());
    }

    /** Los vales con un cruce vivo de una corrida, conciliado o propuesto. */
    public List<Long> valesConCruceVivoDe(long corridaId) {
        return jdbc.sql("""
                        SELECT transaccion_id FROM matches
                        WHERE corrida_id = :corrida AND estado IN ('PROPUESTO','CONFIRMADO')
                        ORDER BY transaccion_id
                        """).param("corrida", corridaId).query(Long.class).list();
    }

    /** El cruce vivo de cada voucher, por voucher. */
    public Map<Long, Long> matchesVivos(List<Long> vouchers) {
        Map<Long, Long> cruces = new HashMap<>();
        if (vouchers.isEmpty()) {
            return cruces;
        }
        jdbc.sql("""
                        SELECT transaccion_id, id FROM matches
                        WHERE estado IN ('PROPUESTO','CONFIRMADO') AND transaccion_id = ANY(CAST(:vouchers AS bigint[]))
                        ORDER BY transaccion_id, id
                        """).param("vouchers", ListaDeIds.comoArreglo(vouchers)).query(fila -> {
            // El de una partida en varias líneas tiene varios: vale el primero (AP-364)
            cruces.putIfAbsent(fila.getLong("transaccion_id"), fila.getLong("id"));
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
        jdbc.sql(
                        "SELECT id, corrida_id FROM matches WHERE id = ANY(CAST(:matches AS bigint[])) AND corrida_id IS NOT NULL")
                .param("matches", ListaDeIds.comoArreglo(matches))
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
                        WHERE estado IN ('PROPUESTO','CONFIRMADO') AND transaccion_id = ANY(CAST(:vouchers AS bigint[]))
                        """).param("vouchers", ListaDeIds.comoArreglo(vouchers)).query(fila -> {
            estados.put(fila.getLong("transaccion_id"), fila.getString("estado"));
        });
        return estados;
    }

    /** Un cruce, con lo que hace falta para que una persona lo trate. */
    public record MatchFila(
            long id,
            long transaccionId,
            long partidaErpId,
            String identidadHash,
            String regla,
            long bankPackId,
            Long corridaId,
            String estado) {}

    public Optional<MatchFila> porId(long id) {
        return jdbc.sql("""
                        SELECT id, transaccion_id, partida_erp_id, identidad_hash, regla_aplicada, bank_pack_id,
                               corrida_id, estado
                        FROM matches WHERE id = :id
                        """)
                .param("id", id)
                .query((fila, n) -> new MatchFila(
                        fila.getLong("id"),
                        fila.getLong("transaccion_id"),
                        fila.getLong("partida_erp_id"),
                        fila.getString("identidad_hash"),
                        fila.getString("regla_aplicada"),
                        fila.getLong("bank_pack_id"),
                        fila.getObject("corrida_id", Long.class),
                        fila.getString("estado")))
                .optional();
    }

    /**
     * Confirma un cruce propuesto, con quién y cuándo. Solo cambia el que sigue propuesto: de dos personas que lo
     * confirman a la vez, una sola lo consigue (CA-020-04).
     *
     * @return si se confirmó
     */
    public boolean confirmar(long id, long usuarioId, OffsetDateTime ahora) {
        return jdbc.sql("""
                        UPDATE matches SET estado = 'CONFIRMADO', confirmado_por = :usuario, confirmado_at = :ahora
                        WHERE id = :id AND estado = 'PROPUESTO'
                        """)
                        .param("usuario", usuarioId)
                        .param("ahora", ahora)
                        .param("id", id)
                        .update()
                == 1;
    }

    /**
     * Rechaza un cruce propuesto, con quién y cuándo; deja de estar vivo y su cuenta por cobrar queda libre.
     *
     * @return si se rechazó
     */
    public boolean rechazar(long id, long usuarioId, OffsetDateTime ahora) {
        return jdbc.sql("""
                        UPDATE matches SET estado = 'RECHAZADO', rechazado_por = :usuario, rechazado_at = :ahora
                        WHERE id = :id AND estado = 'PROPUESTO'
                        """)
                        .param("usuario", usuarioId)
                        .param("ahora", ahora)
                        .param("id", id)
                        .update()
                == 1;
    }

    /**
     * Un cruce que hace una persona al elegir otra cuenta por cobrar: nace confirmado y no es de ninguna corrida
     * (DEC-058 p. 1). Falla si la cuenta por cobrar ya tiene un cruce vivo ({@code ux_match_cxc_vivo}).
     *
     * @return su id
     */
    public long insertarManual(
            long transaccionId,
            long partidaErpId,
            String identidadHash,
            String regla,
            long bankPackId,
            long usuarioId,
            OffsetDateTime ahora) {
        return insertarManual(transaccionId, partidaErpId, identidadHash, regla, bankPackId, usuarioId, ahora, false);
    }

    /**
     * Lo mismo; con {@code variasLineas}, el cruce es una de las líneas de una partida en varias líneas, y el vale
     * puede tener otros cruces vivos como él (AP-364; V010).
     */
    public long insertarManual(
            long transaccionId,
            long partidaErpId,
            String identidadHash,
            String regla,
            long bankPackId,
            long usuarioId,
            OffsetDateTime ahora,
            boolean variasLineas) {
        return insertarManual(
                transaccionId,
                partidaErpId,
                identidadHash,
                regla,
                bankPackId,
                usuarioId,
                ahora,
                variasLineas,
                BigDecimal.ZERO);
    }

    /** Lo mismo, con la diferencia de valor que aceptó una persona: el vale menos la cuenta por cobrar (AP-367). */
    public long insertarManual(
            long transaccionId,
            long partidaErpId,
            String identidadHash,
            String regla,
            long bankPackId,
            long usuarioId,
            OffsetDateTime ahora,
            boolean variasLineas,
            BigDecimal diferencia) {
        return jdbc.sql("""
                        INSERT INTO matches (transaccion_id, partida_erp_id, identidad_hash, tipo, regla_aplicada,
                                             bank_pack_id, corrida_id, diferencia_valor, estado, confirmado_por,
                                             confirmado_at, varias_lineas)
                        VALUES (:transaccion, :partida, :identidad, 'MANUAL', :regla, :pack, NULL, :diferencia,
                                'CONFIRMADO', :usuario, :ahora, :variasLineas)
                        RETURNING id
                        """)
                .param("transaccion", transaccionId)
                .param("partida", partidaErpId)
                .param("identidad", identidadHash)
                .param("regla", regla)
                .param("pack", bankPackId)
                .param("usuario", usuarioId)
                .param("ahora", ahora)
                .param("variasLineas", variasLineas)
                .param("diferencia", diferencia)
                .query(Long.class)
                .single();
    }

    /**
     * Por vale, las identidades de las cuentas por cobrar con las que una persona rechazó cruzarlo: ese par no se
     * vuelve a proponer (AP-264).
     */
    public Map<Long, Set<String>> rechazadosDeLosArchivos(List<Long> archivos) {
        Map<Long, Set<String>> rechazados = new HashMap<>();
        if (archivos.isEmpty()) {
            return rechazados;
        }
        jdbc.sql("""
                        SELECT m.transaccion_id, m.identidad_hash FROM matches m
                        JOIN transacciones_canonicas t ON t.id = m.transaccion_id
                        WHERE m.estado = 'RECHAZADO' AND t.archivo_id IN (:archivos)
                        """).param("archivos", archivos).query(fila -> {
            rechazados
                    .computeIfAbsent(fila.getLong("transaccion_id"), vale -> new HashSet<>())
                    .add(fila.getString("identidad_hash"));
        });
        return rechazados;
    }

    /** Lo mismo, para unos vales por su id. */
    public Map<Long, Set<String>> rechazadosDe(List<Long> vouchers) {
        Map<Long, Set<String>> rechazados = new HashMap<>();
        if (vouchers.isEmpty()) {
            return rechazados;
        }
        jdbc.sql("""
                        SELECT transaccion_id, identidad_hash FROM matches
                        WHERE estado = 'RECHAZADO' AND transaccion_id = ANY(CAST(:vouchers AS bigint[]))
                        """).param("vouchers", ListaDeIds.comoArreglo(vouchers)).query(fila -> {
            rechazados
                    .computeIfAbsent(fila.getLong("transaccion_id"), vale -> new HashSet<>())
                    .add(fila.getString("identidad_hash"));
        });
        return rechazados;
    }
}
