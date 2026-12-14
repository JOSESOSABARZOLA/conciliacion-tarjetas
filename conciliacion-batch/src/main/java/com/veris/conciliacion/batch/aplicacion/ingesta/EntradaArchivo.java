package com.veris.conciliacion.batch.aplicacion.ingesta;

import java.io.InputStream;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Un archivo que llega, por cualquier vía. Su contenido es no confiable (DEC-014).
 *
 * @param nombre nombre con el que llegó; solo se guarda como dato, nunca como ruta (SEC-051)
 * @param origen por dónde llegó
 * @param tipo qué dice quien lo entrega que es; se comprueba por su contenido
 * @param bancoCodigo código del banco; vacío en los que interpreta el pack común
 * @param usuarioId quien lo entrega: la persona en una carga manual, el usuario SISTEMA en la recepción automática
 * @param contenido el contenido; lo cierra quien lo abrió
 * @param proceso el proceso de carga al que pertenece, si llegó con otros para una sola corrida (AP-369)
 */
public record EntradaArchivo(
        String nombre,
        OrigenArchivo origen,
        TipoInsumo tipo,
        String bancoCodigo,
        long usuarioId,
        InputStream contenido,
        Optional<UUID> proceso) {

    public EntradaArchivo {
        Objects.requireNonNull(nombre, "nombre");
        Objects.requireNonNull(origen, "origen");
        Objects.requireNonNull(tipo, "tipo");
        Objects.requireNonNull(contenido, "contenido");
        Objects.requireNonNull(proceso, "proceso");
    }

    /** Un archivo que llega solo, sin proceso de carga. */
    public EntradaArchivo(
            String nombre,
            OrigenArchivo origen,
            TipoInsumo tipo,
            String bancoCodigo,
            long usuarioId,
            InputStream contenido) {
        this(nombre, origen, tipo, bancoCodigo, usuarioId, contenido, Optional.empty());
    }
}
