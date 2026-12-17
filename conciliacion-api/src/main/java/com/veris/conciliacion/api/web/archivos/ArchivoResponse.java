package com.veris.conciliacion.api.web.archivos;

import java.util.List;

/**
 * Un archivo recibido y validado (201 de OPA-006). {@code totalMonto} es {@code Dinero}: texto con dos decimales.
 * {@code rechazados} son los archivos de un ZIP que no se aceptaron, aunque la entrega sea válida (AP-407).
 */
public record ArchivoResponse(
        long id, String estado, long totalRegistros, String totalMonto, List<ArchivoRechazadoResponse> rechazados) {}
