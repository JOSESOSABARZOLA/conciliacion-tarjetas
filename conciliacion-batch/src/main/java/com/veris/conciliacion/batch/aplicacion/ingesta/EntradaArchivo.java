package com.veris.conciliacion.batch.aplicacion.ingesta;

import java.io.InputStream;
import java.util.Objects;

/**
 * Un archivo que llega, por cualquier vía. Su contenido es no confiable (DEC-014).
 *
 * @param nombre nombre con el que llegó; solo se guarda como dato, nunca como ruta (SEC-051)
 * @param origen por dónde llegó
 * @param tipo qué dice quien lo entrega que es; se comprueba por su contenido
 * @param bancoCodigo código del banco; vacío en los que interpreta el pack común
 * @param usuarioId quien lo entrega: la persona en una carga manual, el usuario SISTEMA en la recepción automática
 * @param contenido el contenido; lo cierra quien lo abrió
 */
public record EntradaArchivo(
        String nombre,
        OrigenArchivo origen,
        TipoInsumo tipo,
        String bancoCodigo,
        long usuarioId,
        InputStream contenido) {

    public EntradaArchivo {
        Objects.requireNonNull(nombre, "nombre");
        Objects.requireNonNull(origen, "origen");
        Objects.requireNonNull(tipo, "tipo");
        Objects.requireNonNull(contenido, "contenido");
    }
}
