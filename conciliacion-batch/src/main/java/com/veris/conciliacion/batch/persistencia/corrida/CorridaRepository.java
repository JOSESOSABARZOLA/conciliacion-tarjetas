package com.veris.conciliacion.batch.persistencia.corrida;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** {@code corridas} y {@code corrida_archivos}, con JDBC. Lo usa solo el servicio de la corrida (R-06). */
@Repository
public class CorridaRepository {

    private static final String EN_EJECUCION = "EN_EJECUCION";

    /** Lo que se sella en una corrida nueva (DEC-006 p. 4; DOC-013 §3.1.6). */
    public record CorridaNueva(
            long bancoId,
            long bankPackId,
            String packVersion,
            String gitCommit,
            String packHash,
            int schemaVersion,
            Long cargaReporteId,
            long corteId,
            long creadaPor) {}

    /**
     * Una corrida, con su sello.
     *
     * @param cargaReporteId vacío en la preparación, que no lleva el reporte del ERP (V007; AP-293)
     */
    public record CorridaFila(
            long id,
            long bancoId,
            long bankPackId,
            Long cargaReporteId,
            long corteId,
            String estado,
            Long jobInstanceId,
            long creadaPor) {}

    private final JdbcClient jdbc;

    public CorridaRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Crea la corrida {@code EN_EJECUCION}.
     *
     * @param tipo {@code PREPARACION}, sin carga del reporte, o {@code CONCILIACION}, con ella ({@code ck_corr_carga})
     * @throws org.springframework.dao.DuplicateKeyException si ya hay una en ejecución del mismo banco y corte
     *     ({@code ux_corr_en_ejecucion})
     */
    public long crear(CorridaNueva corrida, String tipo) {
        return jdbc.sql("""
                        INSERT INTO corridas (banco_id, bank_pack_id, pack_version, git_commit, pack_hash, schema_version,
                                              carga_reporte_id, corte_id, tipo, estado, created_by)
                        VALUES (:banco, :pack, :version, :commit, :hash, :esquema, :carga, :corte, :tipo,
                                'EN_EJECUCION', :usuario)
                        RETURNING id
                        """)
                .param("tipo", tipo)
                .param("banco", corrida.bancoId())
                .param("pack", corrida.bankPackId())
                .param("version", corrida.packVersion())
                .param("commit", corrida.gitCommit())
                .param("hash", corrida.packHash())
                .param("esquema", corrida.schemaVersion())
                .param("carga", corrida.cargaReporteId())
                .param("corte", corrida.corteId())
                .param("usuario", corrida.creadaPor())
                .query(Long.class)
                .single();
    }

    /**
     * Crea un reproceso {@code EN_EJECUCION} enlazado a la corrida de la que parte (RF-044; FLN-07), con el pack y la
     * carga del reporte que se sellan en él.
     *
     * @throws org.springframework.dao.DuplicateKeyException si ya hay una en ejecución del mismo banco y corte
     */
    public long crearReproceso(CorridaNueva corrida, long origenId) {
        return jdbc.sql("""
                        INSERT INTO corridas (banco_id, bank_pack_id, pack_version, git_commit, pack_hash, schema_version,
                                              carga_reporte_id, corte_id, tipo, corrida_origen_id, estado, created_by)
                        VALUES (:banco, :pack, :version, :commit, :hash, :esquema, :carga, :corte, 'REPROCESO_ERRORES',
                                :origen, 'EN_EJECUCION', :usuario)
                        RETURNING id
                        """)
                .param("banco", corrida.bancoId())
                .param("pack", corrida.bankPackId())
                .param("version", corrida.packVersion())
                .param("commit", corrida.gitCommit())
                .param("hash", corrida.packHash())
                .param("esquema", corrida.schemaVersion())
                .param("carga", corrida.cargaReporteId())
                .param("corte", corrida.corteId())
                .param("origen", origenId)
                .param("usuario", corrida.creadaPor())
                .query(Long.class)
                .single();
    }

    public void anotarArchivos(long corridaId, List<Long> archivos) {
        for (long archivo : archivos) {
            jdbc.sql("INSERT INTO corrida_archivos (corrida_id, archivo_id) VALUES (:corrida, :archivo)"
                            + " ON CONFLICT DO NOTHING")
                    .param("corrida", corridaId)
                    .param("archivo", archivo)
                    .update();
        }
    }

    public Optional<CorridaFila> porId(long id) {
        return jdbc.sql("""
                        SELECT id, banco_id, bank_pack_id, carga_reporte_id, corte_id, estado, job_instance_id, created_by
                        FROM corridas WHERE id = :id
                        """)
                .param("id", id)
                .query((fila, n) -> new CorridaFila(
                        fila.getLong("id"),
                        fila.getLong("banco_id"),
                        fila.getLong("bank_pack_id"),
                        fila.getObject("carga_reporte_id", Long.class),
                        fila.getLong("corte_id"),
                        fila.getString("estado"),
                        fila.getObject("job_instance_id", Long.class),
                        fila.getLong("created_by")))
                .optional();
    }

    /** Una corrida con lo que se muestra de ella: su sello, sus fechas y su resultado en JSON. */
    public record CorridaDetalleFila(
            long id,
            long bancoId,
            long corteId,
            String tipo,
            Long corridaOrigenId,
            String estado,
            String packVersion,
            String gitCommit,
            Long parametrosVersionId,
            String parametrosHash,
            OffsetDateTime iniciadaAt,
            OffsetDateTime finalizadaAt,
            String resultados) {}

    public Optional<CorridaDetalleFila> detalle(long id) {
        return jdbc.sql("""
                        SELECT id, banco_id, corte_id, tipo, corrida_origen_id, estado, pack_version, git_commit,
                               parametros_version_id, parametros_hash, iniciada_at, finalizada_at,
                               CAST(resultados AS text) AS resultados
                        FROM corridas WHERE id = :id
                        """)
                .param("id", id)
                .query((fila, n) -> new CorridaDetalleFila(
                        fila.getLong("id"),
                        fila.getLong("banco_id"),
                        fila.getLong("corte_id"),
                        fila.getString("tipo"),
                        fila.getObject("corrida_origen_id", Long.class),
                        fila.getString("estado"),
                        fila.getString("pack_version"),
                        fila.getString("git_commit"),
                        fila.getObject("parametros_version_id", Long.class),
                        fila.getString("parametros_hash"),
                        fila.getObject("iniciada_at", OffsetDateTime.class),
                        fila.getObject("finalizada_at", OffsetDateTime.class),
                        fila.getString("resultados")))
                .optional();
    }

    /** Una corrida en una lista, con su resultado guardado tal cual. */
    public record CorridaListada(
            long id,
            long bancoId,
            long corteId,
            String tipo,
            String estado,
            OffsetDateTime iniciadaAt,
            OffsetDateTime finalizadaAt,
            String resultados) {}

    /** Los filtros de la lista; un nulo es «sin filtro». */
    public record FiltrosDeCorridas(
            Long bancoId, Long corteId, String tipo, String estado, OffsetDateTime desde, OffsetDateTime antesDe) {}

    public long contar(FiltrosDeCorridas filtros) {
        Map<String, Object> parametros = new HashMap<>();
        return jdbc.sql("SELECT count(*) FROM corridas" + donde(filtros, parametros))
                .params(parametros)
                .query(Long.class)
                .single();
    }

    /** Las corridas de la más reciente a la más antigua, o al revés; el orden es fijo, nunca texto del usuario. */
    public List<CorridaListada> lista(FiltrosDeCorridas filtros, boolean recientesPrimero, int desde, int cuantos) {
        Map<String, Object> parametros = new HashMap<>();
        parametros.put("desde", desde);
        parametros.put("cuantos", cuantos);
        String orden = recientesPrimero ? "iniciada_at DESC, id DESC" : "iniciada_at ASC, id ASC";
        return jdbc.sql("SELECT id, banco_id, corte_id, tipo, estado, iniciada_at, finalizada_at,"
                        + " CAST(resultados AS text) AS resultados FROM corridas" + donde(filtros, parametros)
                        + " ORDER BY " + orden + " OFFSET :desde LIMIT :cuantos")
                .params(parametros)
                .query((fila, n) -> new CorridaListada(
                        fila.getLong("id"),
                        fila.getLong("banco_id"),
                        fila.getLong("corte_id"),
                        fila.getString("tipo"),
                        fila.getString("estado"),
                        fila.getObject("iniciada_at", OffsetDateTime.class),
                        fila.getObject("finalizada_at", OffsetDateTime.class),
                        fila.getString("resultados")))
                .list();
    }

    private static String donde(FiltrosDeCorridas filtros, Map<String, Object> parametros) {
        List<String> condiciones = new ArrayList<>();
        condicion(condiciones, parametros, "banco_id = :banco", "banco", filtros.bancoId());
        condicion(condiciones, parametros, "corte_id = :corte", "corte", filtros.corteId());
        condicion(condiciones, parametros, "tipo = :tipo", "tipo", filtros.tipo());
        condicion(condiciones, parametros, "estado = :estado", "estado", filtros.estado());
        condicion(condiciones, parametros, "iniciada_at >= :inicio", "inicio", filtros.desde());
        condicion(condiciones, parametros, "iniciada_at < :fin", "fin", filtros.antesDe());
        return condiciones.isEmpty() ? "" : " WHERE " + String.join(" AND ", condiciones);
    }

    private static void condicion(
            List<String> condiciones, Map<String, Object> parametros, String sql, String nombre, Object valor) {
        if (valor != null) {
            condiciones.add(sql);
            parametros.put(nombre, valor);
        }
    }

    /** La última corrida de un corte, en cualquier estado. */
    public record CorridaDelCorte(long id, String estado) {}

    public Optional<CorridaDelCorte> ultimaDelCorte(long corteId) {
        return jdbc.sql("SELECT id, estado FROM corridas WHERE corte_id = :corte ORDER BY id DESC LIMIT 1")
                .param("corte", corteId)
                .query((fila, n) -> new CorridaDelCorte(fila.getLong("id"), fila.getString("estado")))
                .optional();
    }

    /** Una corrida que usó un archivo: como insumo o como carga del reporte del ERP. */
    public record UsoDeArchivo(long archivoId, long corridaId, String estado) {}

    public List<UsoDeArchivo> usosDeArchivos(Collection<Long> archivoIds) {
        if (archivoIds.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("""
                        SELECT ca.archivo_id, c.id, c.estado FROM corrida_archivos ca
                        JOIN corridas c ON c.id = ca.corrida_id WHERE ca.archivo_id IN (:archivos)
                        UNION
                        SELECT c.carga_reporte_id, c.id, c.estado FROM corridas c WHERE c.carga_reporte_id IN (:archivos)
                        ORDER BY 1, 2
                        """)
                .param("archivos", archivoIds)
                .query((fila, n) -> new UsoDeArchivo(fila.getLong(1), fila.getLong(2), fila.getString(3)))
                .list();
    }

    public List<Long> archivos(long corridaId) {
        return jdbc.sql("SELECT archivo_id FROM corrida_archivos WHERE corrida_id = :corrida ORDER BY archivo_id")
                .param("corrida", corridaId)
                .query(Long.class)
                .list();
    }

    /** La instancia del job que la ejecuta (DEC-058 p. 1); no cambia una vez anotada. */
    public void anotarJob(long corridaId, long jobInstanceId) {
        jdbc.sql("UPDATE corridas SET job_instance_id = :job WHERE id = :id AND job_instance_id IS NULL")
                .param("job", jobInstanceId)
                .param("id", corridaId)
                .update();
    }

    /**
     * Termina una corrida en ejecución.
     *
     * @param estado {@code COMPLETADA} o {@code FALLIDA}
     * @param resultados en JSON; en una completada, con el esquema de {@code ck_corr_resultados}
     * @return si estaba en ejecución
     */
    public boolean terminar(long corridaId, String estado, String resultados, OffsetDateTime finalizada) {
        return jdbc.sql("""
                                UPDATE corridas SET estado = :estado, resultados = CAST(:resultados AS jsonb),
                                                    finalizada_at = :fin
                                WHERE id = :id AND estado = 'EN_EJECUCION'
                                """)
                        .param("estado", estado)
                        .param("resultados", resultados)
                        .param("fin", finalizada)
                        .param("id", corridaId)
                        .update()
                == 1;
    }

    /** La última corrida completada de un corte y si cuadra, según su resultado (DEC-007). */
    public record CorridaCompletada(long id, boolean cuadra) {}

    /**
     * La última conciliación o reproceso completado del corte: la preparación no cuenta, porque no cruza con las cuentas
     * por cobrar (AP-293).
     */
    public Optional<CorridaCompletada> ultimaCompletada(long corteId) {
        return jdbc.sql("""
                        SELECT id, coalesce((resultados->>'cuadra_conteo')::boolean, false)
                                   AND coalesce((resultados->>'cuadra_monto')::boolean, false) AS cuadra
                        FROM corridas WHERE corte_id = :corte AND estado = 'COMPLETADA' AND tipo <> 'PREPARACION'
                        ORDER BY id DESC LIMIT 1
                        """)
                .param("corte", corteId)
                .query((fila, n) -> new CorridaCompletada(fila.getLong("id"), fila.getBoolean("cuadra")))
                .optional();
    }

    /** La última corrida completada de un tipo en el corte, si la hay (AP-293). */
    public Optional<Long> ultimaCompletadaDeTipo(long corteId, String tipo) {
        return jdbc.sql("""
                        SELECT id FROM corridas WHERE corte_id = :corte AND tipo = :tipo AND estado = 'COMPLETADA'
                        ORDER BY id DESC LIMIT 1
                        """)
                .param("corte", corteId)
                .param("tipo", tipo)
                .query(Long.class)
                .optional();
    }

    /**
     * Los archivos que prepararon las preparaciones completadas del corte y siguen procesados: los insumos de su
     * conciliación (AP-293).
     */
    public List<Long> archivosPreparados(long corteId) {
        return jdbc.sql("""
                        SELECT DISTINCT ca.archivo_id FROM corrida_archivos ca
                        JOIN corridas c ON c.id = ca.corrida_id
                        JOIN archivos_ingestados a ON a.id = ca.archivo_id
                        WHERE c.corte_id = :corte AND c.tipo = 'PREPARACION' AND c.estado = 'COMPLETADA'
                          AND a.estado = 'PROCESADO'
                        ORDER BY ca.archivo_id
                        """).param("corte", corteId).query(Long.class).list();
    }

    /** Si hay una corrida en ejecución de ese corte, de cualquier banco. */
    public boolean hayEnEjecucion(long corteId) {
        return jdbc.sql("SELECT count(*) FROM corridas WHERE corte_id = :corte AND estado = :estado")
                        .param("corte", corteId)
                        .param("estado", EN_EJECUCION)
                        .query(Long.class)
                        .single()
                > 0;
    }

    /** Si hay una corrida en ejecución de ese banco y corte. */
    public boolean hayEnEjecucion(long bancoId, long corteId) {
        return jdbc.sql("SELECT count(*) FROM corridas WHERE banco_id = :banco AND corte_id = :corte"
                                + " AND estado = :estado")
                        .param("banco", bancoId)
                        .param("corte", corteId)
                        .param("estado", EN_EJECUCION)
                        .query(Long.class)
                        .single()
                > 0;
    }

    public List<Long> enEjecucion() {
        return jdbc.sql("SELECT id FROM corridas WHERE estado = :estado ORDER BY id")
                .param("estado", EN_EJECUCION)
                .query(Long.class)
                .list();
    }
}
