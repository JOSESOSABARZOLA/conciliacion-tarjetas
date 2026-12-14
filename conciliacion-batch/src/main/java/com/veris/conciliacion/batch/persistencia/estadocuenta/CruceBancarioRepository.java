package com.veris.conciliacion.batch.persistencia.estadocuenta;

import com.veris.conciliacion.batch.persistencia.compartido.ListaDeIds;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * {@code cruces_bancarios} y sus líneas, con JDBC (CMP-EST). Cada cruce de Diners es de una liquidación con un crédito
 * del estado de cuenta (DIN-12); la cabecera y sus líneas cuadran al confirmar la transacción (V002) y el estado de
 * las líneas sigue al de la cabecera ({@code ON UPDATE CASCADE}).
 */
@Repository
public class CruceBancarioRepository {

    private static final String NATURALEZA = "CREDITO";

    /** Una propuesta de cruce débil de una liquidación con un crédito (DIN-11; AP-226). */
    public record PropuestaNueva(
            long bancoId,
            long bankPackId,
            String regla,
            long liquidacionId,
            long partidaId,
            BigDecimal importeLiquidacion,
            BigDecimal importeMovimiento) {}

    /** Un crédito de un cruce manual con lo que aporta (AP-296). */
    public record CreditoAplicado(long partidaId, BigDecimal importe) {}

    /**
     * Un cruce que decide una persona entre los créditos posibles de una liquidación (AP-296): uno o varios créditos,
     * cuando el liquidador partió el pago en varios depósitos.
     */
    public record CruceManual(
            long bancoId,
            long bankPackId,
            String regla,
            long liquidacionId,
            BigDecimal importeLiquidacion,
            List<CreditoAplicado> creditos) {

        public CruceManual {
            creditos = List.copyOf(creditos);
        }
    }

    /**
     * Un cruce con su liquidación y su movimiento: una fila por cada crédito del cruce.
     *
     * @param diferencia el monto del movimiento menos el de la liquidación, tal como se propuso
     */
    public record CruceFila(long id, long liquidacionId, long partidaId, String estado, BigDecimal diferencia) {}

    private static final String COLUMNAS = """
            SELECT c.id, l.liquidacion_id, p.partida_estado_cuenta_id, c.estado, c.diferencia
            FROM cruces_bancarios c
            JOIN cruce_bancario_liquidaciones l ON l.cruce_bancario_id = c.id
            JOIN cruce_bancario_partidas p ON p.cruce_bancario_id = c.id
            """;

    /** La clase de los bloqueos consultivos de las confirmaciones en bloque de un corte (AP-372). */
    private static final int CLASE_DE_BLOQUEO = 372;

    private final NamedParameterJdbcTemplate jdbc;

    public CruceBancarioRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** @return el id del cruce propuesto, con su línea de liquidación y la del movimiento */
    public long proponer(PropuestaNueva propuesta) {
        Long id = jdbc.queryForObject(
                """
                INSERT INTO cruces_bancarios (banco_id, naturaleza, tipo, regla_aplicada, bank_pack_id,
                                              importe_liquidaciones, importe_movimientos, estado)
                VALUES (:banco, :naturaleza, 'DEBIL', :regla, :pack, :liquidacion, :movimiento, 'PROPUESTO')
                RETURNING id
                """,
                new MapSqlParameterSource("banco", propuesta.bancoId())
                        .addValue("naturaleza", NATURALEZA)
                        .addValue("regla", propuesta.regla())
                        .addValue("pack", propuesta.bankPackId())
                        .addValue("liquidacion", propuesta.importeLiquidacion())
                        .addValue("movimiento", propuesta.importeMovimiento()),
                Long.class);
        long cruce = id == null ? 0 : id;
        jdbc.update(
                """
                INSERT INTO cruce_bancario_liquidaciones (cruce_bancario_id, naturaleza, estado, liquidacion_id,
                                                          importe_aplicado)
                VALUES (:cruce, :naturaleza, 'PROPUESTO', :liquidacion, :importe)
                """,
                new MapSqlParameterSource("cruce", cruce)
                        .addValue("naturaleza", NATURALEZA)
                        .addValue("liquidacion", propuesta.liquidacionId())
                        .addValue("importe", propuesta.importeLiquidacion()));
        jdbc.update(
                """
                INSERT INTO cruce_bancario_partidas (cruce_bancario_id, naturaleza, estado, partida_estado_cuenta_id,
                                                     importe_aplicado)
                VALUES (:cruce, :naturaleza, 'PROPUESTO', :partida, :importe)
                """,
                new MapSqlParameterSource("cruce", cruce)
                        .addValue("naturaleza", NATURALEZA)
                        .addValue("partida", propuesta.partidaId())
                        .addValue("importe", propuesta.importeMovimiento()));
        return cruce;
    }

    /**
     * Un cruce manual propuesto (AP-296), con su liquidación y todos sus créditos. Quien lo crea lo confirma o lo rechaza
     * en la misma transacción; la base comprueba al confirmarla que la cabecera cuadra con sus líneas (tg_cb_cuadra).
     *
     * @return su id
     */
    public long proponerManual(CruceManual cruce) {
        BigDecimal movimientos =
                cruce.creditos().stream().map(CreditoAplicado::importe).reduce(BigDecimal.ZERO, BigDecimal::add);
        Long id = jdbc.queryForObject(
                """
                INSERT INTO cruces_bancarios (banco_id, naturaleza, tipo, regla_aplicada, bank_pack_id,
                                              importe_liquidaciones, importe_movimientos, estado)
                VALUES (:banco, :naturaleza, 'MANUAL', :regla, :pack, :liquidacion, :movimiento, 'PROPUESTO')
                RETURNING id
                """,
                new MapSqlParameterSource("banco", cruce.bancoId())
                        .addValue("naturaleza", NATURALEZA)
                        .addValue("regla", cruce.regla())
                        .addValue("pack", cruce.bankPackId())
                        .addValue("liquidacion", cruce.importeLiquidacion())
                        .addValue("movimiento", movimientos),
                Long.class);
        long nuevo = id == null ? 0 : id;
        jdbc.update(
                """
                INSERT INTO cruce_bancario_liquidaciones (cruce_bancario_id, naturaleza, estado, liquidacion_id,
                                                          importe_aplicado)
                VALUES (:cruce, :naturaleza, 'PROPUESTO', :liquidacion, :importe)
                """,
                new MapSqlParameterSource("cruce", nuevo)
                        .addValue("naturaleza", NATURALEZA)
                        .addValue("liquidacion", cruce.liquidacionId())
                        .addValue("importe", cruce.importeLiquidacion()));
        for (CreditoAplicado credito : cruce.creditos()) {
            jdbc.update(
                    """
                    INSERT INTO cruce_bancario_partidas (cruce_bancario_id, naturaleza, estado,
                                                         partida_estado_cuenta_id, importe_aplicado)
                    VALUES (:cruce, :naturaleza, 'PROPUESTO', :partida, :importe)
                    """,
                    new MapSqlParameterSource("cruce", nuevo)
                            .addValue("naturaleza", NATURALEZA)
                            .addValue("partida", credito.partidaId())
                            .addValue("importe", credito.importe()));
        }
        return nuevo;
    }

    /** Los cruces de unas liquidaciones, en cualquier estado, del más antiguo al más reciente. */
    public List<CruceFila> deLiquidaciones(Collection<Long> liquidaciones) {
        if (liquidaciones.isEmpty()) {
            return List.of();
        }
        return jdbc.query(
                COLUMNAS + " WHERE l.liquidacion_id IN (:liquidaciones) ORDER BY c.id",
                new MapSqlParameterSource("liquidaciones", liquidaciones),
                (fila, n) -> fila(fila));
    }

    /** La liquidación del cruce vivo de cada movimiento que tiene uno, por movimiento. */
    public Map<Long, Long> liquidacionDelCruceVivo(Collection<Long> partidas) {
        Map<Long, Long> vivos = new HashMap<>();
        if (partidas.isEmpty()) {
            return vivos;
        }
        jdbc.query(
                COLUMNAS
                        + " WHERE p.partida_estado_cuenta_id = ANY(CAST(:partidas AS bigint[]))"
                        + " AND c.estado IN ('PROPUESTO','CONFIRMADO')",
                new MapSqlParameterSource("partidas", ListaDeIds.comoArreglo(partidas)),
                (RowCallbackHandler)
                        fila -> vivos.put(fila.getLong("partida_estado_cuenta_id"), fila.getLong("liquidacion_id")));
        return vivos;
    }

    /**
     * Lo que escribió la persona en la última decisión de cada cruce: la justificación de la diferencia que aceptó o el
     * motivo del rechazo. Está en la auditoría de la decisión (AP-277; OPA-077, OPA-078).
     *
     * @return por cruce, solo los que tienen texto
     */
    public Map<Long, String> textoDeLaDecision(Collection<Long> cruces) {
        Map<Long, String> textos = new HashMap<>();
        if (cruces.isEmpty()) {
            return textos;
        }
        jdbc.query("""
                SELECT DISTINCT ON (au.registro_id) au.registro_id,
                       COALESCE(au.contexto->>'justificacion', au.contexto->>'motivo') AS texto
                FROM auditoria au
                WHERE au.tabla = 'cruces_bancarios' AND au.registro_id IN (:cruces)
                  AND au.accion IN ('CRUCE_BANCARIO_CONFIRMADO', 'CRUCE_BANCARIO_RECHAZADO')
                ORDER BY au.registro_id, au.created_at DESC, au.id DESC
                """, new MapSqlParameterSource("cruces", cruces), (RowCallbackHandler) fila -> {
            String texto = fila.getString("texto");
            if (texto != null) {
                textos.put(fila.getLong("registro_id"), texto);
            }
        });
        return textos;
    }

    public Optional<CruceFila> porId(long id) {
        return jdbc
                .query(COLUMNAS + " WHERE c.id = :id", new MapSqlParameterSource("id", id), (fila, n) -> fila(fila))
                .stream()
                .findFirst();
    }

    /**
     * Ordena en una transacción las confirmaciones en bloque de un corte (AP-372): la segunda espera a que termine la
     * primera y ve lo que dejó. Se libera al terminar la transacción. No detiene la confirmación de uno: esa la ordena la
     * actualización condicional del cruce.
     */
    public void bloquearCorte(long corteId) {
        jdbc.queryForList(
                "SELECT pg_advisory_xact_lock(:clase, CAST(:corte AS integer))",
                new MapSqlParameterSource("clase", CLASE_DE_BLOQUEO).addValue("corte", corteId));
    }

    /** @return si pasó de propuesto a confirmado, con quién y cuándo (D-3) */
    public boolean confirmar(long id, long usuarioId, OffsetDateTime ahora) {
        return jdbc.update(
                        "UPDATE cruces_bancarios SET estado = 'CONFIRMADO', confirmado_por = :usuario,"
                                + " confirmado_at = :ahora WHERE id = :id AND estado = 'PROPUESTO'",
                        new MapSqlParameterSource("id", id)
                                .addValue("usuario", usuarioId)
                                .addValue("ahora", ahora))
                == 1;
    }

    /** Los cruces propuestos con un movimiento o una liquidación de esos archivos, ya anulados (AP-321). */
    public List<Long> propuestosDeArchivosAnulados(List<Long> archivos) {
        return jdbc.queryForList("""
                SELECT c.id FROM cruces_bancarios c
                WHERE c.estado = 'PROPUESTO'
                  AND (EXISTS (SELECT 1 FROM cruce_bancario_partidas p
                               JOIN partidas_estado_cuenta m ON m.id = p.partida_estado_cuenta_id
                               WHERE p.cruce_bancario_id = c.id AND m.archivo_id IN (:archivos)
                                 AND m.estado_conciliacion = 'ANULADA')
                    OR EXISTS (SELECT 1 FROM cruce_bancario_liquidaciones l
                               JOIN liquidaciones q ON q.id = l.liquidacion_id
                               WHERE l.cruce_bancario_id = c.id AND q.archivo_id IN (:archivos)
                                 AND q.estado = 'ANULADA'))
                ORDER BY c.id
                """, new MapSqlParameterSource("archivos", archivos), Long.class);
    }

    /** @return si pasó de propuesto a rechazado, con quién y cuándo */
    public boolean rechazar(long id, long usuarioId, OffsetDateTime ahora) {
        return jdbc.update(
                        "UPDATE cruces_bancarios SET estado = 'RECHAZADO', rechazado_por = :usuario,"
                                + " rechazado_at = :ahora WHERE id = :id AND estado = 'PROPUESTO'",
                        new MapSqlParameterSource("id", id)
                                .addValue("usuario", usuarioId)
                                .addValue("ahora", ahora))
                == 1;
    }

    private static CruceFila fila(ResultSet fila) throws SQLException {
        return new CruceFila(
                fila.getLong("id"),
                fila.getLong("liquidacion_id"),
                fila.getLong("partida_estado_cuenta_id"),
                fila.getString("estado"),
                fila.getBigDecimal("diferencia"));
    }
}
