package com.veris.conciliacion.batch.aplicacion.ingesta;

import java.util.Arrays;

/** El formato de un archivo según su contenido, nunca según su extensión (SEC-053; DEC-014). */
enum FormatoArchivo {
    /** Excel 97-2003: un contenedor OLE2. */
    EXCEL_97(new byte[] {(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0, (byte) 0xA1, (byte) 0xB1, 0x1A, (byte) 0xE1}),
    ZIP(new byte[] {'P', 'K', 0x03, 0x04}),
    OTRO(new byte[0]);

    static final int BYTES_DE_FIRMA = 8;

    private final byte[] firma;

    FormatoArchivo(byte[] firma) {
        this.firma = firma;
    }

    static FormatoArchivo de(byte[] cabecera) {
        for (FormatoArchivo formato : values()) {
            if (formato.firma.length > 0
                    && cabecera.length >= formato.firma.length
                    && Arrays.equals(Arrays.copyOf(cabecera, formato.firma.length), formato.firma)) {
                return formato;
            }
        }
        return OTRO;
    }
}
