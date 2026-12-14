package com.veris.conciliacion.batch.persistencia.errores;

import com.veris.conciliacion.batch.persistencia.compartido.ListaDeIds;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Repository;

/** {@code errores_conciliacion}, con JDBC y por lotes (DEC-031). Lo usa solo el servicio de errores (R-06). */
@Repository
public class ErrorConciliacionRepository {

    /**
     * Un error que registra la corrida.
     *
     * @param liquidacionId la liquidación del vale ({@code ciclo_id})
     * @param candidatos las cuentas por cobrar candidatas, en JSON, o vacío
     */
    public record ErrorNuevo(
            long transaccionId,
            long corridaId,
            Long liquidacionId,
            long corteId,
            String motivo,
            String detalle,
            String candidatos) {}

    /**
     * Un vale con un error abierto no recibe otro ({@code ux_err_tx_abierto}): repetir el paso no duplica nada. Uno
     * cuyo error se descartó tampoco: el descarte se mantiene (AP-223).
     */
    private static final String INSERTAR = """
            INSERT INTO errores_conciliacion (transaccion_id, origen, corrida_id, ciclo_id, corte_id, motivo, detalle,
                                              candidatos, estado)
            SELECT CAST(:transaccion AS bigint), 'CORRIDA', CAST(:corrida AS bigint), CAST(:liquidacion AS bigint),
                   CAST(:corte AS bigint), CAST(:motivo AS text), CAST(:detalle AS text), CAST(:candidatos AS jsonb),
                   'ABIERTO'
            WHERE NOT EXISTS (SELECT 1 FROM errores_conciliacion d
                              WHERE d.transaccion_id = CAST(:transaccion AS bigint) AND d.estado = 'DESCARTADO')
            ON CONFLICT (transaccion_id) WHERE estado NOT IN ('RESUELTO_MATCH','RESUELTO_SOBRANTE','DESCARTADO')
            DO NOTHING
            """;

    private final NamedParameterJdbcTemplate plantilla;

    public ErrorConciliacionRepository(NamedParameterJdbcTemplate plantilla) {
        this.plantilla = plantilla;
    }

    private static final String CERRADOS = "('RESUELTO_MATCH','RESUELTO_SOBRANTE','DESCARTADO')";
    /** Los estados en que una persona puede tratar el error (AP-223). */
    private static final String TRATABLES = "('ABIERTO','EN_INVESTIGACION')";
    /** Al salir del reproceso sin cruzar, vuelve a investigación si alguien lo tenía asignado. */
    private static final String ESTADO_AL_VOLVER =
            "CASE WHEN asignado_a IS NULL THEN 'ABIERTO' ELSE 'EN_INVESTIGACION' END";

    private static final String COLUMNAS_DE_LA_FILA = "id, transaccion_id, motivo, detalle,"
            + " CAST(candidatos AS text) AS candidatos, estado, asignado_a, resuelto_match_id";

    /** Cuántos errores de un corte siguen pendientes y cuántos se resolvieron o descartaron. */
    public record Recuentos(long pendientes, long resueltos) {}

    public Recuentos recuentos(long corteId) {
        return plantilla.queryForObject(
                "SELECT count(*) FILTER (WHERE estado NOT IN " + CERRADOS + ") AS pendientes,"
                        + " count(*) FILTER (WHERE estado IN " + CERRADOS + ") AS resueltos"
                        + " FROM errores_conciliacion WHERE corte_id = :corte",
                new MapSqlParameterSource("corte", corteId),
                (fila, n) -> new Recuentos(fila.getLong("pendientes"), fila.getLong("resueltos")));
    }

    /** Un error pendiente: su motivo y su voucher. */
    public record Pendiente(String motivo, long transaccionId) {}

    public List<Pendiente> pendientes(long corteId) {
        return plantilla.query(
                "SELECT motivo, transaccion_id FROM errores_conciliacion WHERE corte_id = :corte"
                        + " AND estado NOT IN " + CERRADOS + " ORDER BY id",
                new MapSqlParameterSource("corte", corteId),
                (fila, n) -> new Pendiente(fila.getString("motivo"), fila.getLong("transaccion_id")));
    }

    /**
     * Un error con lo que se muestra en la bandeja.
     *
     * @param asignadoA quién lo investiga, si alguien
     * @param resueltoMatchId el cruce que lo resolvió, si lo hay
     */
    public record ErrorFila(
            long id,
            long transaccionId,
            String motivo,
            String detalle,
            String candidatos,
            String estado,
            Long asignadoA,
            Long resueltoMatchId) {}

    /** Una página de los errores de un corte, opcionalmente de un motivo y un estado, en orden de id. */
    public List<ErrorFila> pagina(long corteId, String motivo, String estado, long desde, int cuantos) {
        return plantilla.query(
                "SELECT " + COLUMNAS_DE_LA_FILA + " FROM errores_conciliacion" + donde(motivo, estado)
                        + " ORDER BY id LIMIT :cuantos OFFSET :desde",
                filtros(corteId, motivo, estado).addValue("cuantos", cuantos).addValue("desde", desde),
                (fila, n) -> fila(fila));
    }

    public long contar(long corteId, String motivo, String estado) {
        return plantilla.queryForObject(
                "SELECT count(*) FROM errores_conciliacion" + donde(motivo, estado),
                filtros(corteId, motivo, estado),
                Long.class);
    }

    /**
     * Solo con los filtros presentes: un {@code (:motivo IS NULL OR motivo = :motivo)} no puede usar un índice cuando
     * PostgreSQL elige un plan genérico para la sentencia preparada (AP-323).
     */
    private static String donde(String motivo, String estado) {
        return " WHERE corte_id = :corte" + (motivo == null ? "" : " AND motivo = :motivo")
                + (estado == null ? "" : " AND estado = :estado");
    }

    private static MapSqlParameterSource filtros(long corteId, String motivo, String estado) {
        return new MapSqlParameterSource("corte", corteId)
                .addValue("motivo", motivo)
                .addValue("estado", estado);
    }

    /** Cuántos errores siguen abiertos en un corte: ni resueltos ni descartados. */
    public long abiertosDelCorte(long corteId) {
        return plantilla.queryForObject(
                "SELECT count(*) FROM errores_conciliacion WHERE corte_id = :corte"
                        + " AND estado NOT IN ('RESUELTO_MATCH','RESUELTO_SOBRANTE','DESCARTADO')",
                new MapSqlParameterSource("corte", corteId),
                Long.class);
    }

    public void insertar(List<ErrorNuevo> errores) {
        SqlParameterSource[] lote = errores.stream()
                .map(error -> new MapSqlParameterSource()
                        .addValue("transaccion", error.transaccionId())
                        .addValue("corrida", error.corridaId())
                        .addValue("liquidacion", error.liquidacionId())
                        .addValue("corte", error.corteId())
                        .addValue("motivo", error.motivo())
                        .addValue("detalle", error.detalle())
                        .addValue("candidatos", error.candidatos()))
                .toArray(SqlParameterSource[]::new);
        plantilla.batchUpdate(INSERTAR, lote);
    }

    public Optional<ErrorFila> porId(long id) {
        return plantilla
                .query(
                        "SELECT " + COLUMNAS_DE_LA_FILA + " FROM errores_conciliacion WHERE id = :id",
                        new MapSqlParameterSource("id", id),
                        (fila, n) -> fila(fila))
                .stream()
                .findFirst();
    }

    /** El corte de un error, para comprobar que sigue abierto antes de tratarlo. */
    public Optional<Long> corteDe(long id) {
        return plantilla
                .query(
                        "SELECT corte_id FROM errores_conciliacion WHERE id = :id",
                        new MapSqlParameterSource("id", id),
                        (fila, n) -> fila.getLong("corte_id"))
                .stream()
                .findFirst();
    }

    /** Un error y su vale. */
    public record ErrorDeVale(long id, long transaccionId) {}

    /**
     * Los errores que puede volver a cruzar un reproceso: los que una persona puede tratar, salvo los rechazos del
     * liquidador (DEC-008 §2.4) y los vales que no cumplen las fórmulas del pack (AP-293, D-P2 a), que nunca cruzan.
     */
    public List<ErrorDeVale> reprocesables(long corteId) {
        return plantilla.query(
                "SELECT id, transaccion_id FROM errores_conciliacion WHERE corte_id = :corte AND estado IN " + TRATABLES
                        + " AND motivo NOT IN ('RECHAZO_BANCO','FORMULA_INCUMPLIDA') ORDER BY id",
                new MapSqlParameterSource("corte", corteId),
                (fila, n) -> new ErrorDeVale(fila.getLong("id"), fila.getLong("transaccion_id")));
    }

    /** Los errores de un corte que un reproceso tiene en curso. */
    public List<ErrorDeVale> enReproceso(long corteId) {
        return plantilla.query(
                "SELECT id, transaccion_id FROM errores_conciliacion WHERE corte_id = :corte"
                        + " AND estado = 'EN_REPROCESO' ORDER BY id",
                new MapSqlParameterSource("corte", corteId),
                (fila, n) -> new ErrorDeVale(fila.getLong("id"), fila.getLong("transaccion_id")));
    }

    /** @return cuántos pasaron a {@code EN_REPROCESO} */
    public int pasarAReproceso(List<Long> ids) {
        if (ids.isEmpty()) {
            return 0;
        }
        return plantilla.update(
                "UPDATE errores_conciliacion SET estado = 'EN_REPROCESO' WHERE id = ANY(CAST(:ids AS bigint[])) AND estado IN "
                        + TRATABLES,
                new MapSqlParameterSource("ids", ListaDeIds.comoArreglo(ids)));
    }

    /** El cruce que resolvió el vale de un error en reproceso. */
    public record ResolucionPorCruce(long transaccionId, long matchId) {}

    /** @return los errores resueltos, por su id */
    public List<Long> resolverPorCruce(List<ResolucionPorCruce> resoluciones, long usuarioId, OffsetDateTime ahora) {
        List<Long> resueltos = new ArrayList<>();
        for (ResolucionPorCruce resolucion : resoluciones) {
            resueltos.addAll(plantilla.queryForList(
                    "UPDATE errores_conciliacion SET estado = 'RESUELTO_MATCH', resuelto_match_id = :match,"
                            + " resuelto_por = :usuario, resuelto_at = :ahora,"
                            + " intentos_reproceso = intentos_reproceso + 1, ultimo_reproceso_at = :ahora"
                            + " WHERE transaccion_id = :transaccion AND estado = 'EN_REPROCESO' RETURNING id",
                    new MapSqlParameterSource("match", resolucion.matchId())
                            .addValue("usuario", usuarioId)
                            .addValue("ahora", ahora)
                            .addValue("transaccion", resolucion.transaccionId()),
                    Long.class));
        }
        return resueltos;
    }

    /** Lo que se sabe de un vale que siguió sin cruzar en el reproceso: su motivo, quizá otro, y sus candidatas. */
    public record Reclasificacion(long transaccionId, String motivo, String detalle, String candidatos) {}

    /** Los que siguen sin cruzar vuelven a la bandeja con su nuevo motivo y un intento más (RF-044 p. 4). */
    public void reabrir(List<Reclasificacion> reclasificados, OffsetDateTime ahora) {
        SqlParameterSource[] lote = reclasificados.stream()
                .map(error -> new MapSqlParameterSource("transaccion", error.transaccionId())
                        .addValue("motivo", error.motivo())
                        .addValue("detalle", error.detalle())
                        .addValue("candidatos", error.candidatos())
                        .addValue("ahora", ahora))
                .toArray(SqlParameterSource[]::new);
        plantilla.batchUpdate(
                "UPDATE errores_conciliacion SET estado = " + ESTADO_AL_VOLVER + ", motivo = :motivo,"
                        + " detalle = :detalle, candidatos = CAST(:candidatos AS jsonb),"
                        + " intentos_reproceso = intentos_reproceso + 1, ultimo_reproceso_at = :ahora"
                        + " WHERE transaccion_id = :transaccion AND estado = 'EN_REPROCESO'",
                lote);
    }

    /** Un reproceso que falla devuelve sus errores a la bandeja tal como estaban, sin contar el intento. */
    public int liberarReproceso(long corteId) {
        return plantilla.update(
                "UPDATE errores_conciliacion SET estado = " + ESTADO_AL_VOLVER
                        + " WHERE corte_id = :corte AND estado = 'EN_REPROCESO'",
                new MapSqlParameterSource("corte", corteId));
    }

    /** @return el estado en que queda, o vacío si el error ya no se podía descartar */
    public Optional<String> descartar(long id, String justificacion, long usuarioId, OffsetDateTime ahora) {
        return plantilla
                .queryForList(
                        "UPDATE errores_conciliacion SET estado = 'DESCARTADO', justificacion = :justificacion,"
                                + " resuelto_por = :usuario, resuelto_at = :ahora"
                                + " WHERE id = :id AND estado IN " + TRATABLES + " RETURNING estado",
                        new MapSqlParameterSource("id", id)
                                .addValue("justificacion", justificacion)
                                .addValue("usuario", usuarioId)
                                .addValue("ahora", ahora),
                        String.class)
                .stream()
                .findFirst();
    }

    /**
     * El error de una partida en varias líneas que la analista concilia (AP-364): queda resuelto con el primero de sus
     * cruces y con su justificación. Vacío si ya no se podía tratar.
     */
    public Optional<String> resolverConVariasLineas(
            long id, long matchId, String justificacion, long usuarioId, OffsetDateTime ahora) {
        return resolverConCruceManual(id, "PARTIDA_EN_VARIAS_LINEAS", matchId, justificacion, usuarioId, ahora);
    }

    /**
     * El error de un motivo que una persona resolvió con un cruce manual (AP-364, AP-367): queda resuelto con ese cruce
     * y con su justificación. Vacío si ya no se podía tratar o es de otro motivo.
     */
    public Optional<String> resolverConCruceManual(
            long id, String motivo, long matchId, String justificacion, long usuarioId, OffsetDateTime ahora) {
        return plantilla
                .queryForList(
                        "UPDATE errores_conciliacion SET estado = 'RESUELTO_MATCH', resuelto_match_id = :match,"
                                + " justificacion = :justificacion, resuelto_por = :usuario, resuelto_at = :ahora"
                                + " WHERE id = :id AND motivo = :motivo AND estado IN " + TRATABLES
                                + " RETURNING estado",
                        new MapSqlParameterSource("id", id)
                                .addValue("motivo", motivo)
                                .addValue("match", matchId)
                                .addValue("justificacion", justificacion)
                                .addValue("usuario", usuarioId)
                                .addValue("ahora", ahora),
                        String.class)
                .stream()
                .findFirst();
    }

    /**
     * Los errores abiertos de los vales de archivos anulados (AP-321) se descartan con su justificación: el vale ya no
     * existe para la conciliación.
     *
     * @return los descartados
     */
    public List<Long> descartarDeArchivos(
            List<Long> archivos, String justificacion, long usuarioId, OffsetDateTime ahora) {
        return plantilla.queryForList(
                "UPDATE errores_conciliacion SET estado = 'DESCARTADO', justificacion = :justificacion,"
                        + " resuelto_por = :usuario, resuelto_at = :ahora"
                        + " WHERE estado NOT IN " + CERRADOS
                        + " AND transaccion_id IN (SELECT id FROM transacciones_canonicas WHERE archivo_id IN (:archivos))"
                        + " RETURNING id",
                new MapSqlParameterSource("archivos", archivos)
                        .addValue("justificacion", justificacion)
                        .addValue("usuario", usuarioId)
                        .addValue("ahora", ahora),
                Long.class);
    }

    /** @return el estado en que queda, o vacío si el error ya no se podía investigar */
    public Optional<String> investigar(long id, long asignadoA) {
        return plantilla
                .queryForList(
                        "UPDATE errores_conciliacion SET estado = 'EN_INVESTIGACION', asignado_a = :asignado"
                                + " WHERE id = :id AND estado IN " + TRATABLES + " RETURNING estado",
                        new MapSqlParameterSource("id", id).addValue("asignado", asignadoA),
                        String.class)
                .stream()
                .findFirst();
    }

    /** @return si quedó resuelto como sobrante; solo uno que una persona puede tratar */
    public boolean resolverComoSobrante(long id, long usuarioId, OffsetDateTime ahora) {
        return plantilla.update(
                        "UPDATE errores_conciliacion SET estado = 'RESUELTO_SOBRANTE', resuelto_por = :usuario,"
                                + " resuelto_at = :ahora WHERE id = :id AND estado IN " + TRATABLES,
                        new MapSqlParameterSource("id", id)
                                .addValue("usuario", usuarioId)
                                .addValue("ahora", ahora))
                == 1;
    }

    /**
     * Abre un error que registra una persona: el de un sobrante devuelto, con el motivo y el corte de su error de
     * origen (AP-028).
     *
     * @return su id
     */
    public long abrirDePersona(long origenId, String detalle) {
        Long id = plantilla.queryForObject(
                """
                INSERT INTO errores_conciliacion (transaccion_id, origen, ciclo_id, corte_id, motivo, detalle, candidatos,
                                                  estado)
                SELECT transaccion_id, 'PERSONA', ciclo_id, corte_id, motivo, :detalle, candidatos, 'ABIERTO'
                FROM errores_conciliacion WHERE id = :origen
                RETURNING id
                """, new MapSqlParameterSource("origen", origenId).addValue("detalle", detalle), Long.class);
        return id == null ? 0 : id;
    }

    /**
     * Abre el error de un vale cuyo cruce propuesto rechazó una persona (AP-264): lo registra ella, no una corrida.
     *
     * @param candidatos la cuenta por cobrar rechazada, en JSON
     * @return su id
     */
    public long abrirPorRechazo(
            long transaccionId, Long liquidacionId, long corteId, String motivo, String detalle, String candidatos) {
        Long id = plantilla.queryForObject(
                """
                INSERT INTO errores_conciliacion (transaccion_id, origen, ciclo_id, corte_id, motivo, detalle, candidatos,
                                                  estado)
                VALUES (:transaccion, 'PERSONA', :liquidacion, :corte, :motivo, :detalle, CAST(:candidatos AS jsonb),
                        'ABIERTO')
                RETURNING id
                """,
                new MapSqlParameterSource("transaccion", transaccionId)
                        .addValue("liquidacion", liquidacionId)
                        .addValue("corte", corteId)
                        .addValue("motivo", motivo)
                        .addValue("detalle", detalle)
                        .addValue("candidatos", candidatos),
                Long.class);
        return id == null ? 0 : id;
    }

    /** Las candidatas que registró cada error, en JSON, por error; un nulo es «ninguna». */
    public Map<Long, String> candidatos(List<Long> ids) {
        Map<Long, String> candidatos = new HashMap<>();
        if (ids.isEmpty()) {
            return candidatos;
        }
        plantilla.query(
                "SELECT id, CAST(candidatos AS text) AS candidatos FROM errores_conciliacion WHERE id = ANY(CAST(:ids AS bigint[]))",
                new MapSqlParameterSource("ids", ListaDeIds.comoArreglo(ids)),
                (RowCallbackHandler) fila -> candidatos.put(fila.getLong("id"), fila.getString("candidatos")));
        return candidatos;
    }

    private static ErrorFila fila(ResultSet fila) throws SQLException {
        return new ErrorFila(
                fila.getLong("id"),
                fila.getLong("transaccion_id"),
                fila.getString("motivo"),
                fila.getString("detalle"),
                fila.getString("candidatos"),
                fila.getString("estado"),
                fila.getObject("asignado_a", Long.class),
                fila.getObject("resuelto_match_id", Long.class));
    }
}
