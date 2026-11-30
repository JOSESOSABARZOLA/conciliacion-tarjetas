package com.veris.conciliacion.api.web.archivos;

/** Un archivo recibido y validado (201 de OPA-006). {@code totalMonto} es {@code Dinero}: texto con dos decimales. */
public record ArchivoResponse(long id, String estado, long totalRegistros, String totalMonto) {}
