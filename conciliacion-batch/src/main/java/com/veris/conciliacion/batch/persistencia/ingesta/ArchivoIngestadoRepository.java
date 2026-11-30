package com.veris.conciliacion.batch.persistencia.ingesta;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** {@code archivos_ingestados}. Lo usa solo el servicio de ingesta (R-06). */
public interface ArchivoIngestadoRepository extends Repository<ArchivoIngestado, Long> {

    ArchivoIngestado save(ArchivoIngestado archivo);

    Optional<ArchivoIngestado> findById(Long id);

    /** El archivo con esa huella: es única en todo el sistema ({@code ux_archivos_hash}). */
    Optional<ArchivoIngestado> findByHashSha256(String hashSha256);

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

    /** La última carga del reporte de BC que terminó: la que sella una corrida nueva (DEC-006 p. 4). */
    @Query(value = """
                    SELECT * FROM archivos_ingestados
                    WHERE tipo = 'PARTIDAS_ABIERTAS_ERP' AND estado = 'PROCESADO'
                    ORDER BY procesado_at DESC, id DESC LIMIT 1
                    """, nativeQuery = true)
    Optional<ArchivoIngestado> ultimaCargaDelReporte();
}
