package com.veris.conciliacion.batch.persistencia.ingesta;

import java.util.List;
import java.util.Optional;
import org.springframework.data.repository.Repository;

/** {@code archivos_ingestados}. Lo usa solo el servicio de ingesta (R-06). */
public interface ArchivoIngestadoRepository extends Repository<ArchivoIngestado, Long> {

    ArchivoIngestado save(ArchivoIngestado archivo);

    Optional<ArchivoIngestado> findById(Long id);

    /** El archivo con esa huella: es única en todo el sistema ({@code ux_archivos_hash}). */
    Optional<ArchivoIngestado> findByHashSha256(String hashSha256);

    List<ArchivoIngestado> findByArchivoPadreIdOrderById(Long archivoPadreId);
}
