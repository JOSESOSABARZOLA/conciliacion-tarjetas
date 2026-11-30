package com.veris.conciliacion.batch.ingestion;

import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.List;

/**
 * Un canal del que llegan archivos de los liquidadores: hoy la carpeta local que hace de SFTP (DEC-059); mañana, el SFTP
 * de cada liquidador. Solo se lee: nada se borra ni se mueve en el origen (FLN-01).
 */
public interface CanalRecepcion {

    /** Un archivo disponible en el canal. Su nombre es solo un dato (SEC-051). */
    record ArchivoDisponible(String bancoCodigo, String nombre, long tamanoBytes, Instant modificado) {}

    /** El canal no responde o no se puede leer (CA-001-05). */
    final class CanalNoDisponible extends RuntimeException {

        private static final long serialVersionUID = 1L;

        public CanalNoDisponible(String mensaje, Throwable causa) {
            super(mensaje, causa);
        }
    }

    /** Nombre del canal para los registros, sin datos de la infraestructura. */
    String nombre();

    /**
     * @throws CanalNoDisponible si no se puede listar
     */
    List<ArchivoDisponible> listar();

    /** El contenido del archivo; lo cierra quien lo pide. */
    InputStream abrir(ArchivoDisponible archivo) throws IOException;
}
