package com.veris.conciliacion.api.web.exportaciones;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Las respuestas de la exportación al ERP (contrato 0.12.0-borrador; AP-228). */
public final class ExportacionResponses {

    private ExportacionResponses() {}

    /** 200 de {@code GET /cortes/{id}/exportacion/opciones}. */
    public record OpcionesResponse(List<Plantilla> plantillas, long erroresPendientes, long debilesPendientes) {

        public record Plantilla(String plantilla, int lineas, String total) {}
    }

    /** 200 de {@code POST /exportaciones/previsualizar}. */
    public record VistaPreviaResponse(List<Validacion> validaciones, Control control, List<Preview> preview) {

        public record Validacion(String regla, boolean ok, String detalle, List<LineaInvalida> lineasInvalidas) {}

        public record LineaInvalida(int nroLinea, String causa) {}

        public record Control(
                String banco, String cxc, String erroresMasSobrantes, String diferenciasAceptadas, boolean cuadra) {}

        public record Preview(String plantilla, List<Linea> lineas) {}

        public record Linea(int nroLinea, Map<String, String> campos) {}
    }

    /** Esquema {@code Exportacion}. */
    public record ExportacionResponse(
            long id,
            UUID grupoExport,
            long corteId,
            String plantilla,
            String nombre,
            LocalDate fechaContable,
            int totalLineas,
            String totalValor,
            String hash,
            String estado,
            OffsetDateTime generadaAt,
            String numeroDocumentoErp,
            OffsetDateTime contabilizadoAt,
            String errorDetalle) {}

    /** El estado en que queda tras una transición (EST-07). */
    public record EstadoResponse(String estado) {}

    /** Esquema {@code Exportable}. */
    public record ExportableResponse(
            long id,
            String tipo,
            Long bancoId,
            String periodo,
            Long corridaId,
            int totalFilas,
            String hash,
            OffsetDateTime generadoAt,
            String generadoPor) {}
}
