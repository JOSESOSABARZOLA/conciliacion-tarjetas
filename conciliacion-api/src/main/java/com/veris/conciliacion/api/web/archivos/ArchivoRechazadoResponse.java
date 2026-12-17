package com.veris.conciliacion.api.web.archivos;

import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService.ArchivoRechazado;
import java.util.List;

/** Un archivo rechazado de una entrega o de un corte, con su motivo (contrato 0.35.0-borrador; AP-407). */
public record ArchivoRechazadoResponse(long id, String nombre, String motivo) {

    public static List<ArchivoRechazadoResponse> de(List<ArchivoRechazado> rechazados) {
        return rechazados.stream()
                .map(uno -> new ArchivoRechazadoResponse(uno.id(), uno.nombre(), uno.motivo()))
                .toList();
    }
}
