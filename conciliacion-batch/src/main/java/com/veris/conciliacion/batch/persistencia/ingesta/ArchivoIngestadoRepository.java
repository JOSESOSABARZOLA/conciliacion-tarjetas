package com.veris.conciliacion.batch.persistencia.ingesta;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** {@code archivos_ingestados}. Lo usa solo el servicio de ingesta (R-06). */
public interface ArchivoIngestadoRepository extends Repository<ArchivoIngestado, Long> {

    ArchivoIngestado save(ArchivoIngestado archivo);

    Optional<ArchivoIngestado> findById(Long id);

    /**
     * El archivo con esa huella que no está anulado: es único ({@code ux_archivos_hash}). Uno idéntico a un anulado se
     * puede volver a recibir (AP-321).
     */
    @Query(
            value = "SELECT * FROM archivos_ingestados WHERE hash_sha256 = :huella AND estado <> 'ANULADO'",
            nativeQuery = true)
    Optional<ArchivoIngestado> noAnuladoConHuella(@Param("huella") String huella);

    List<ArchivoIngestado> findByArchivoPadreIdOrderById(Long archivoPadreId);

    List<ArchivoIngestado> findByIdInOrderById(Collection<Long> ids);

    /**
     * Los Excel de liquidación de un banco en un corte que esperan su corrida (AP-191): los validados y los de una
     * corrida que falló.
     */
    @Query(value = """
                    SELECT * FROM archivos_ingestados
                    WHERE banco_id = :banco AND tipo = 'LIQUIDACION' AND estado IN ('VALIDADO','ERROR_PROCESO')
                      AND metadatos ->> 'corte_id' = CAST(:corte AS text)
                    ORDER BY id
                    """, nativeQuery = true)
    List<ArchivoIngestado> insumosDelCorte(@Param("banco") long bancoId, @Param("corte") long corteId);

    /**
     * El corte que ya tiene una liquidación del proceso de carga (AP-369): todas van al mismo. Vacío si ninguna lo tiene
     * todavía.
     */
    @Query(value = """
                    SELECT CAST(metadatos ->> 'corte_id' AS bigint) FROM archivos_ingestados
                    WHERE banco_id = :banco AND tipo = 'LIQUIDACION' AND estado NOT IN ('RECHAZADO','ANULADO')
                      AND metadatos ->> 'proceso' = :proceso AND metadatos ->> 'corte_id' IS NOT NULL
                    ORDER BY id LIMIT 1
                    """, nativeQuery = true)
    Optional<Long> corteDelProceso(@Param("banco") long bancoId, @Param("proceso") String proceso);

    /**
     * Las liquidaciones rechazadas de las entregas de un corte (AP-407). Un archivo rechazado no tiene corte: es del corte
     * si llegó en un ZIP, o en un proceso de carga, del que el corte tiene alguna liquidación. También cuenta el que se
     * había rechazado antes y volvió a llegar en otro ZIP. De un ZIP rechazado con sus archivos salen solo los archivos.
     */
    @Query(value = """
                    WITH del_corte AS (
                        SELECT id, archivo_padre_id, metadatos ->> 'proceso' AS proceso FROM archivos_ingestados
                        WHERE banco_id = :banco AND tipo = 'LIQUIDACION' AND estado NOT IN ('RECHAZADO','ANULADO')
                          AND metadatos ->> 'corte_id' = CAST(:corte AS text)),
                    entregas AS (
                        SELECT e.id, e.metadatos FROM archivos_ingestados e
                        WHERE e.banco_id = :banco AND e.tipo = 'LIQUIDACION' AND e.estado <> 'ANULADO'
                          AND (e.id IN (SELECT archivo_padre_id FROM del_corte)
                               OR e.metadatos ->> 'proceso' IN (SELECT proceso FROM del_corte)))
                    SELECT r.* FROM archivos_ingestados r
                    WHERE r.banco_id = :banco AND r.tipo = 'LIQUIDACION' AND r.estado = 'RECHAZADO'
                      AND EXISTS (
                          SELECT 1 FROM entregas e
                          WHERE e.id = r.id OR e.id = r.archivo_padre_id
                             OR e.metadatos -> 'miembros'
                                @> jsonb_build_array(jsonb_build_object('archivo_id', r.id)))
                      AND NOT EXISTS (
                          SELECT 1 FROM archivos_ingestados h WHERE h.archivo_padre_id = r.id AND h.estado = 'RECHAZADO')
                    ORDER BY r.id
                    """, nativeQuery = true)
    List<ArchivoIngestado> rechazadosDelCorte(@Param("banco") long bancoId, @Param("corte") long corteId);

    /** Las liquidaciones de unos cortes absorbidos pasan al corte que los absorbió (AP-369). */
    @Modifying(flushAutomatically = true)
    @Query(value = """
                    UPDATE archivos_ingestados
                    SET metadatos = jsonb_set(metadatos, '{corte_id}', to_jsonb(CAST(:corte AS bigint)))
                    WHERE tipo = 'LIQUIDACION' AND CAST(metadatos ->> 'corte_id' AS bigint) IN (:absorbidos)
                    """, nativeQuery = true)
    int moverDeCorte(@Param("absorbidos") Collection<Long> absorbidos, @Param("corte") long corteId);

    /**
     * La última carga del reporte de BC que terminó: la que sella una corrida nueva (DEC-006 p. 4). Si se anuló, no hay
     * ninguna hasta cargar otra: la anterior no vuelve, porque está desactualizada (AP-321).
     */
    @Query(value = """
                    SELECT * FROM (
                        SELECT * FROM archivos_ingestados
                        WHERE tipo = 'PARTIDAS_ABIERTAS_ERP' AND estado IN ('PROCESADO','ANULADO')
                          AND procesado_at IS NOT NULL
                        ORDER BY procesado_at DESC, id DESC LIMIT 1) ultima
                    WHERE estado = 'PROCESADO'
                    """, nativeQuery = true)
    Optional<ArchivoIngestado> ultimaCargaDelReporte();
}
