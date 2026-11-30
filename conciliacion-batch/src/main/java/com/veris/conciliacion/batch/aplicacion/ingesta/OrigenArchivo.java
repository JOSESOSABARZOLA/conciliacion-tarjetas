package com.veris.conciliacion.batch.aplicacion.ingesta;

/** Por dónde llegó un archivo. Los valores son los del modelo ({@code archivos_ingestados.origen}). */
public enum OrigenArchivo {
    SFTP,
    PORTAL,
    CORREO,
    CARPETA_RED,
    CARGA_MANUAL,
    RPA
}
