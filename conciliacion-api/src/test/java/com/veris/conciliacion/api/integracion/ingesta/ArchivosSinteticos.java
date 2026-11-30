package com.veris.conciliacion.api.integracion.ingesta;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.security.SecureRandom;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Archivos sintéticos para las pruebas de la ingesta, generados al vuelo y nunca versionados. Un "Excel" es solo la
 * firma OLE2 seguida de bytes al azar: basta para la ingesta, que comprueba el tipo por el contenido; su lectura llega
 * con la normalización (pieza 4). Pendiente de validar con real.
 */
final class ArchivosSinteticos {

    private static final byte[] FIRMA_OLE2 = {
        (byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0, (byte) 0xA1, (byte) 0xB1, 0x1A, (byte) 0xE1
    };
    private static final int TAMANO_EXCEL = 4096;
    private static final SecureRandom AZAR = new SecureRandom();

    private ArchivosSinteticos() {}

    /** Un Excel 97-2003 sintético, distinto cada vez: su huella nunca coincide con la de otra prueba. */
    static byte[] excel() {
        byte[] contenido = azar(TAMANO_EXCEL);
        System.arraycopy(FIRMA_OLE2, 0, contenido, 0, FIRMA_OLE2.length);
        return contenido;
    }

    static byte[] azar(int tamano) {
        byte[] contenido = new byte[tamano];
        AZAR.nextBytes(contenido);
        return contenido;
    }

    static byte[] zip(Map<String, byte[]> miembros) {
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(salida)) {
            for (Map.Entry<String, byte[]> miembro : miembros.entrySet()) {
                zip.putNextEntry(new ZipEntry(miembro.getKey()));
                zip.write(miembro.getValue());
                zip.closeEntry();
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return salida.toByteArray();
    }
}
