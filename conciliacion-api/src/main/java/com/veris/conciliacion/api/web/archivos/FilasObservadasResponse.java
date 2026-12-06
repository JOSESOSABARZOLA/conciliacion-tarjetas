package com.veris.conciliacion.api.web.archivos;

import com.veris.conciliacion.batch.aplicacion.ingesta.FilasObservadasQueryService.FilasObservadas;
import java.util.List;

/** Las filas observadas o apartadas de un archivo ({@code FilasObservadas} del contrato 0.16.0-borrador; OPA-082). */
public record FilasObservadasResponse(
        long archivoId, String nombre, String estado, String motivoDelRechazo, int total, List<Fila> filas) {

    public record Fila(int fila, String tipo, String motivo, List<Celda> contenido) {}

    public record Celda(String columna, String valor) {}

    static FilasObservadasResponse de(FilasObservadas filas) {
        return new FilasObservadasResponse(
                filas.archivoId(),
                filas.nombre(),
                filas.estado(),
                filas.motivoDelRechazo().orElse(null),
                filas.total(),
                filas.filas().stream()
                        .map(fila -> new Fila(
                                fila.fila(),
                                fila.tipo(),
                                fila.motivo(),
                                fila.contenido().stream()
                                        .map(celda -> new Celda(celda.columna(), celda.valor()))
                                        .toList()))
                        .toList());
    }
}
