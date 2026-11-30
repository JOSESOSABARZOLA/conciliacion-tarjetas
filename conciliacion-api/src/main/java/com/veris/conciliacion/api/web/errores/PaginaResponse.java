package com.veris.conciliacion.api.web.errores;

import java.util.List;

/** Una página al estilo de Spring Data ({@code Pagina} del contrato). */
public record PaginaResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {}
