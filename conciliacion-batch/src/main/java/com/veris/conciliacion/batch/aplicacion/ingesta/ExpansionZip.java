package com.veris.conciliacion.batch.aplicacion.ingesta;

import com.veris.conciliacion.batch.configuracion.PropiedadesEntrada;
import com.veris.conciliacion.core.puertos.AlmacenArchivos;
import com.veris.conciliacion.core.puertos.AlmacenArchivos.ArchivoAlmacenado;
import com.veris.conciliacion.core.puertos.AlmacenArchivos.ArchivoDemasiadoGrande;
import java.io.ByteArrayInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.SequenceInputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipInputStream;

/**
 * Lee un ZIP con los límites de DEC-014 y AP-188 (decisión 5). Guarda en el almacén los archivos de liquidación que
 * trae y anota los demás, como las copias en texto, sin guardarlos aparte: siguen dentro del ZIP original.
 *
 * <p>Se rechaza el ZIP entero si: tiene más archivos de los permitidos; lo descomprimido supera el máximo o la
 * relación de compresión; trae carpetas o un nombre con {@code ..}; un archivo supera el tamaño máximo; trae otro ZIP;
 * o está dañado o cifrado.
 */
final class ExpansionZip {

    /** Qué es cada archivo del ZIP. */
    enum Clase {
        LIQUIDACION,
        COPIA_EN_TEXTO,
        DESCONOCIDO
    }

    /** Un archivo del ZIP; el guardado, si es de liquidación. */
    record Miembro(String nombre, Clase clase, ArchivoAlmacenado almacenado, long tamanoBytes) {}

    /** El ZIP no se acepta, con su motivo. */
    static final class ZipNoValido extends RuntimeException {

        private static final long serialVersionUID = 1L;

        ZipNoValido(String motivo) {
            super(motivo);
        }
    }

    private static final int LARGO_MAXIMO_NOMBRE = 255;
    private static final String EXTENSION_TEXTO = ".txt";
    private static final String DANADO = "El ZIP está dañado o cifrado";

    private ExpansionZip() {}

    static List<Miembro> expandir(
            InputStream zip,
            long tamanoZip,
            PropiedadesEntrada limites,
            Predicate<String> esLiquidacion,
            AlmacenArchivos almacen) {
        Contador contador = new Contador(limites, tamanoZip);
        List<Miembro> miembros = new ArrayList<>();
        try (ZipInputStream lector = new ZipInputStream(zip)) {
            ZipEntry miembro;
            while ((miembro = lector.getNextEntry()) != null) {
                if (miembro.isDirectory()) {
                    throw new ZipNoValido("El ZIP trae carpetas: solo se admiten archivos sueltos");
                }
                if (miembros.size() == limites.zip().miembros()) {
                    throw new ZipNoValido("El ZIP trae más de " + limites.zip().miembros() + " archivos");
                }
                String nombre = nombreSeguro(miembro.getName());
                miembros.add(leer(nombre, lector, contador, limites.tamano(), esLiquidacion, almacen));
            }
        } catch (ZipException e) {
            throw new ZipNoValido(DANADO);
        } catch (IOException e) {
            throw new ZipNoValido("No se pudo leer el ZIP");
        }
        return miembros;
    }

    private static Miembro leer(
            String nombre,
            ZipInputStream lector,
            Contador contador,
            long tamanoMaximo,
            Predicate<String> esLiquidacion,
            AlmacenArchivos almacen)
            throws IOException {
        long antes = contador.total;
        InputStream contenido = sinZipDentro(new Contado(lector, contador));
        if (esLiquidacion.test(nombre)) {
            try {
                ArchivoAlmacenado almacenado = almacen.guardar(contenido, tamanoMaximo);
                return new Miembro(nombre, Clase.LIQUIDACION, almacenado, almacenado.tamanoBytes());
            } catch (ArchivoDemasiadoGrande e) {
                throw new ZipNoValido("El archivo " + nombre + " del ZIP supera el tamaño máximo");
            }
        }
        contenido.transferTo(OutputStream.nullOutputStream());
        Clase clase =
                nombre.toLowerCase(Locale.ROOT).endsWith(EXTENSION_TEXTO) ? Clase.COPIA_EN_TEXTO : Clase.DESCONOCIDO;
        return new Miembro(nombre, clase, null, contador.total - antes);
    }

    /** Mira la firma del archivo antes de leerlo entero: un ZIP dentro de otro se rechaza. */
    private static InputStream sinZipDentro(InputStream contenido) throws IOException {
        byte[] cabecera = contenido.readNBytes(FormatoArchivo.BYTES_DE_FIRMA);
        if (FormatoArchivo.de(cabecera) == FormatoArchivo.ZIP) {
            throw new ZipNoValido("El ZIP trae otro ZIP dentro");
        }
        return new SequenceInputStream(new ByteArrayInputStream(cabecera), contenido);
    }

    /** El nombre de un archivo del ZIP es solo un dato: sin carpetas, sin {@code ..} y sin caracteres de control. */
    static String nombreSeguro(String nombre) {
        boolean valido = nombre != null
                && !nombre.isBlank()
                && nombre.length() <= LARGO_MAXIMO_NOMBRE
                && !nombre.contains("/")
                && !nombre.contains("\\")
                && !nombre.contains("..")
                && nombre.chars().noneMatch(Character::isISOControl);
        if (!valido) {
            throw new ZipNoValido("Un nombre del ZIP no es válido: lleva carpetas, '..' o caracteres de control");
        }
        return nombre;
    }

    /** Lleva la cuenta de lo descomprimido y corta en cuanto se pasa de un límite. */
    private static final class Contador {

        private final long maximo;
        private final long porRelacion;
        private final int relacion;
        private long total;

        Contador(PropiedadesEntrada limites, long tamanoZip) {
            this.maximo = limites.zip().descomprimido();
            this.relacion = limites.zip().relacion();
            this.porRelacion = Math.multiplyExact(Math.max(tamanoZip, 1), (long) relacion);
        }

        void sumar(long leidos) {
            total += leidos;
            if (total > maximo) {
                throw new ZipNoValido("Lo descomprimido supera " + maximo + " bytes");
            }
            if (total > porRelacion) {
                throw new ZipNoValido("La relación de compresión supera " + relacion + " a 1");
            }
        }
    }

    /** El contenido de un archivo del ZIP, contado, que al cerrarse no cierra el ZIP. */
    private static final class Contado extends FilterInputStream {

        private final Contador contador;

        Contado(InputStream lector, Contador contador) {
            super(lector);
            this.contador = contador;
        }

        /** Un fallo al leer es del ZIP, no del almacén que está guardando el miembro. */
        @Override
        public int read() {
            try {
                int leido = super.read();
                if (leido >= 0) {
                    contador.sumar(1);
                }
                return leido;
            } catch (IOException e) {
                throw new ZipNoValido(DANADO);
            }
        }

        @Override
        public int read(byte[] destino, int desde, int cuantos) {
            try {
                int leidos = super.read(destino, desde, cuantos);
                if (leidos > 0) {
                    contador.sumar(leidos);
                }
                return leidos;
            } catch (IOException e) {
                throw new ZipNoValido(DANADO);
            }
        }

        @Override
        public void close() {
            // El ZIP lo cierra quien lo abrió
        }
    }
}
