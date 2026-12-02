package com.veris.conciliacion.api.web.archivos;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * Un archivo recibido ({@code Archivo} del contrato 0.6.0-borrador). Los campos que el dominio puede no tener van
 * nulos (D-01); {@code totalMonto} es {@code Dinero}: texto con dos decimales.
 */
public record ArchivoConsultaResponse(
        long id,
        Long bancoId,
        Long bankPackId,
        String tipo,
        String origen,
        Long descargaRpaId,
        String nombreOriginal,
        String hashSha256,
        long tamanoBytes,
        Long archivoPadreId,
        String estado,
        String errorDetalle,
        Integer totalRegistros,
        String totalMonto,
        OffsetDateTime recibidoAt,
        OffsetDateTime procesadoAt,
        String cargadoPor,
        List<Long> corridaIds) {}
