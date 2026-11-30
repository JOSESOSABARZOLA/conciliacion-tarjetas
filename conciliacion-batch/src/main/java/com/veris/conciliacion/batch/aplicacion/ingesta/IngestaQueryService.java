package com.veris.conciliacion.batch.aplicacion.ingesta;

import com.veris.conciliacion.batch.persistencia.ingesta.ArchivoIngestado;
import com.veris.conciliacion.batch.persistencia.ingesta.ArchivoIngestadoRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Consultas de los archivos ingresados. Solo lee. */
@Service
public class IngestaQueryService {

    static final String CORTE = "corte_id";

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final ArchivoIngestadoRepository archivos;

    public IngestaQueryService(ArchivoIngestadoRepository archivos) {
        this.archivos = archivos;
    }

    /**
     * Un Excel de liquidación validado que espera su normalización.
     *
     * @param corteId el corte que se le aseguró al validarlo (AP-188)
     * @param finDelCorte el último día de ese corte
     */
    public record ArchivoParaNormalizar(
            long archivoId,
            long bancoId,
            long bankPackId,
            long corteId,
            LocalDate finDelCorte,
            String rutaAlmacen,
            String nombre) {}

    /**
     * Los Excel de liquidación de un archivo que esperan su normalización: él mismo o, si es un ZIP, sus archivos hijos.
     * Uno ya normalizado no vuelve a salir.
     */
    @Transactional(readOnly = true)
    public List<ArchivoParaNormalizar> paraNormalizar(long archivoId) {
        ArchivoIngestado archivo = archivos.findById(archivoId)
                .orElseThrow(() -> new IllegalArgumentException("No existe el archivo " + archivoId));
        List<ArchivoIngestado> hijos = archivos.findByArchivoPadreIdOrderById(archivoId);
        return (hijos.isEmpty() ? List.of(archivo) : hijos)
                .stream()
                        .map(IngestaQueryService::paraNormalizar)
                        .flatMap(Optional::stream)
                        .toList();
    }

    private static Optional<ArchivoParaNormalizar> paraNormalizar(ArchivoIngestado archivo) {
        boolean pendiente = EstadoArchivo.VALIDADO.name().equals(archivo.getEstado())
                && TipoInsumo.LIQUIDACION.name().equals(archivo.getTipo())
                && archivo.getTotalRegistros() == null
                && archivo.getMetadatos() != null;
        if (!pendiente) {
            return Optional.empty();
        }
        JsonNode metadatos = JSON.readTree(archivo.getMetadatos());
        JsonNode corte = metadatos.path(CORTE);
        JsonNode hasta = metadatos.path("corte").path("hasta");
        if (!corte.isNumber() || !hasta.isString()) {
            return Optional.empty();
        }
        return Optional.of(new ArchivoParaNormalizar(
                archivo.getId(),
                archivo.getBancoId(),
                archivo.getBankPackId(),
                corte.longValue(),
                LocalDate.parse(hasta.stringValue()),
                archivo.getRutaAlmacen(),
                archivo.getNombreOriginal()));
    }
}
