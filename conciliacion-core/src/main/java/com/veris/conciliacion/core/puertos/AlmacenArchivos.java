package com.veris.conciliacion.core.puertos;

import java.io.InputStream;

/**
 * Puerto del almacén de archivos (DEC-008, DEC-023): los originales, los archivos al ERP y los exportables. Se
 * direcciona por la huella SHA-256 del contenido; el nombre de un archivo nunca se usa como ruta (SEC-051).
 */
public interface AlmacenArchivos {

    /**
     * Guarda una copia idéntica byte a byte del contenido (CA-002-01). Si ya estaba guardado, devuelve el mismo
     * archivo sin duplicarlo.
     *
     * @param tamanoMaximoBytes límite del archivo (SEC-050); se comprueba al copiar, antes de guardar
     * @throws ArchivoDemasiadoGrande si el contenido supera el límite; no queda nada guardado
     * @throws AlmacenNoDisponible si la copia no se puede guardar (CA-002-04); no queda nada a medias
     */
    ArchivoAlmacenado guardar(InputStream contenido, long tamanoMaximoBytes);

    /**
     * Abre un archivo guardado.
     *
     * @param ruta la que devolvió {@link #guardar}
     * @throws IllegalArgumentException si la ruta no es una del almacén
     * @throws AlmacenNoDisponible si el archivo no existe o no se puede leer
     */
    InputStream abrir(String ruta);

    /**
     * Un archivo guardado.
     *
     * @param huella SHA-256 del contenido, en hexadecimal en minúsculas
     * @param tamanoBytes tamaño del contenido
     * @param ruta ruta dentro del almacén, derivada de la huella
     * @param yaExistia si el mismo contenido ya estaba guardado
     */
    record ArchivoAlmacenado(String huella, long tamanoBytes, String ruta, boolean yaExistia) {}

    /** El contenido supera el tamaño máximo (SEC-050). */
    final class ArchivoDemasiadoGrande extends RuntimeException {

        private static final long serialVersionUID = 1L;

        private final long limiteBytes;

        public ArchivoDemasiadoGrande(long limiteBytes) {
            super("El archivo supera el tamaño máximo de " + limiteBytes + " bytes");
            this.limiteBytes = limiteBytes;
        }

        public long limiteBytes() {
            return limiteBytes;
        }
    }

    /** El almacén no pudo guardar o leer el archivo (CA-002-04). */
    final class AlmacenNoDisponible extends RuntimeException {

        private static final long serialVersionUID = 1L;

        public AlmacenNoDisponible(String mensaje, Throwable causa) {
            super(mensaje, causa);
        }
    }
}
