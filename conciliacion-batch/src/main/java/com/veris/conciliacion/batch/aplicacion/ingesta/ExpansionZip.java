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
import java.util.Optional;
import java.util.function.Predicate;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipInputStream;

/**
 * Lee un ZIP con los límites de DEC-014 y AP-188 (decisión 5). Guarda en el almacén los archivos de liquidación que
 * trae y anota los demás, como las copias en texto o los que el pack deshabilita, sin guardarlos aparte: siguen dentro
 * del ZIP original.
 *
 * <p>Los archivos pueden venir sueltos o todos dentro de una sola carpeta en la raíz, como llegan del SFTP de Diners
 * (AP-254). La carpeta se quita del nombre y queda solo como dato: nunca se usa como ruta (SEC-051).
 *
 * <p>Se rechaza el ZIP entero si: tiene más archivos de los permitidos; lo descomprimido supera el máximo o la
 * relación de compresión; trae más de una carpeta, subcarpetas, archivos sueltos junto a la carpeta o un nombre con
 * {@code ..}; un archivo supera el tamaño máximo; trae otro ZIP; o está dañado o cifrado.
 *
 * <p>Las copias en texto que acompañan a cada Excel se descartan sin guardarse ni leerse, y no cuentan para el máximo de
 * archivos ni para el de lo descomprimido (AP-390). Al leer el ZIP en flujo sus bytes pasan igual para llegar al
 * siguiente archivo, así que siguen bajo la relación de compresión: una copia fabricada como bomba también se corta.
 */
final class ExpansionZip {

    /** Qué es cada archivo del ZIP. */
    enum Clase {
        LIQUIDACION,
        COPIA_EN_TEXTO,
        /** El pack dice que no se procesa (AP-253): se anota con su motivo y no se lee. */
        DESHABILITADO,
        DESCONOCIDO
    }

    /** Cómo se reconoce cada archivo del ZIP por su nombre: deshabilitado, de liquidación o ninguno de los dos. */
    record Criterio(Predicate<String> deshabilitado, Predicate<String> esLiquidacion) {}

    /** Un archivo del ZIP, con su nombre sin la carpeta; el guardado, si es de liquidación. */
    record Miembro(String nombre, Clase clase, ArchivoAlmacenado almacenado, long tamanoBytes) {}

    /** Lo que trae el ZIP: la carpeta de la raíz, si viene en una, y sus archivos. */
    record Contenido(Optional<String> carpeta, List<Miembro> miembros) {}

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

    static Contenido expandir(
            InputStream zip, long tamanoZip, PropiedadesEntrada limites, Criterio criterio, AlmacenArchivos almacen) {
        Contador contador = new Contador(limites, tamanoZip);
        CarpetaRaiz carpeta = new CarpetaRaiz();
        List<Miembro> miembros = new ArrayList<>();
        int queCuentan = 0;
        try (ZipInputStream lector = new ZipInputStream(zip)) {
            ZipEntry miembro;
            while ((miembro = lector.getNextEntry()) != null) {
                if (miembro.isDirectory()) {
                    carpeta.anotarEntrada(miembro.getName());
                    continue;
                }
                String nombre = nombreSeguro(carpeta.quitar(miembro.getName()));
                boolean cuenta = !esCopiaEnTexto(nombre, criterio);
                if (cuenta && queCuentan == limites.zip().miembros()) {
                    throw new ZipNoValido("El ZIP trae más de " + limites.zip().miembros() + " archivos");
                }
                if (cuenta) {
                    queCuentan++;
                }
                miembros.add(leer(nombre, cuenta, lector, contador, limites.tamano(), criterio, almacen));
            }
        } catch (ZipException e) {
            throw new ZipNoValido(DANADO);
        } catch (IOException e) {
            throw new ZipNoValido("No se pudo leer el ZIP");
        }
        return new Contenido(carpeta.nombre(), List.copyOf(miembros));
    }

    private static Miembro leer(
            String nombre,
            boolean cuenta,
            ZipInputStream lector,
            Contador contador,
            long tamanoMaximo,
            Criterio criterio,
            AlmacenArchivos almacen)
            throws IOException {
        long antes = contador.todo;
        InputStream contenido = sinZipDentro(new Contado(lector, contador, cuenta));
        if (!criterio.deshabilitado().test(nombre) && criterio.esLiquidacion().test(nombre)) {
            try {
                ArchivoAlmacenado almacenado = almacen.guardar(contenido, tamanoMaximo);
                return new Miembro(nombre, Clase.LIQUIDACION, almacenado, almacenado.tamanoBytes());
            } catch (ArchivoDemasiadoGrande e) {
                throw new ZipNoValido("El archivo " + nombre + " del ZIP supera el tamaño máximo");
            }
        }
        contenido.transferTo(OutputStream.nullOutputStream());
        return new Miembro(nombre, claseSinGuardar(nombre, criterio), null, contador.todo - antes);
    }

    private static Clase claseSinGuardar(String nombre, Criterio criterio) {
        if (criterio.deshabilitado().test(nombre)) {
            return Clase.DESHABILITADO;
        }
        return nombre.toLowerCase(Locale.ROOT).endsWith(EXTENSION_TEXTO) ? Clase.COPIA_EN_TEXTO : Clase.DESCONOCIDO;
    }

    private static boolean esCopiaEnTexto(String nombre, Criterio criterio) {
        return claseSinGuardar(nombre, criterio) == Clase.COPIA_EN_TEXTO
                && !criterio.esLiquidacion().test(nombre);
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

    /**
     * La única carpeta que puede traer el ZIP: en la raíz y sin más niveles. Los archivos van todos sueltos o todos
     * dentro de ella. Como mucho admite una entrada de carpeta, así que las entradas de carpeta no necesitan otro
     * límite.
     */
    private static final class CarpetaRaiz {

        private static final String VARIAS = "El ZIP trae más de una carpeta: solo se admite una en la raíz";
        private static final String MEZCLA =
                "El ZIP trae archivos sueltos y una carpeta: deben venir todos sueltos o todos en una carpeta";

        private String nombre;
        private boolean entradaVista;
        private boolean haySueltos;

        /** Una entrada de carpeta, que termina en {@code /}: solo una, y en la raíz. */
        void anotarEntrada(String ruta) {
            if (entradaVista) {
                throw new ZipNoValido(VARIAS);
            }
            entradaVista = true;
            String carpeta = ruta.substring(0, ruta.length() - 1);
            if (carpeta.contains("/")) {
                throw new ZipNoValido("El ZIP trae subcarpetas: solo se admite una carpeta en la raíz");
            }
            fijar(carpeta);
        }

        /** El nombre del archivo sin la carpeta de la raíz. */
        String quitar(String ruta) {
            int barra = ruta.indexOf('/');
            if (barra < 0) {
                if (nombre != null) {
                    throw new ZipNoValido(MEZCLA);
                }
                haySueltos = true;
                return ruta;
            }
            String resto = ruta.substring(barra + 1);
            if (resto.contains("/")) {
                throw new ZipNoValido("El ZIP trae subcarpetas: solo se admite una carpeta en la raíz");
            }
            fijar(ruta.substring(0, barra));
            return resto;
        }

        Optional<String> nombre() {
            return Optional.ofNullable(nombre);
        }

        private void fijar(String carpeta) {
            String segura = nombreSeguro(carpeta);
            if (haySueltos) {
                throw new ZipNoValido(MEZCLA);
            }
            if (nombre != null && !nombre.equals(segura)) {
                throw new ZipNoValido(VARIAS);
            }
            nombre = segura;
        }
    }

    /**
     * Lleva la cuenta de lo descomprimido y corta en cuanto se pasa de un límite: el máximo, con lo que cuenta; la
     * relación de compresión, con todo lo que pasa, copias en texto incluidas (AP-390).
     */
    private static final class Contador {

        private final long maximo;
        private final long porRelacion;
        private final int relacion;
        private long total;
        private long todo;

        Contador(PropiedadesEntrada limites, long tamanoZip) {
            this.maximo = limites.zip().descomprimido();
            this.relacion = limites.zip().relacion();
            this.porRelacion = Math.multiplyExact(Math.max(tamanoZip, 1), (long) relacion);
        }

        void sumar(long leidos, boolean cuenta) {
            todo += leidos;
            if (cuenta) {
                total += leidos;
            }
            if (total > maximo) {
                throw new ZipNoValido("Lo descomprimido supera " + maximo + " bytes");
            }
            if (todo > porRelacion) {
                throw new ZipNoValido("La relación de compresión supera " + relacion + " a 1");
            }
        }
    }

    /** El contenido de un archivo del ZIP, contado, que al cerrarse no cierra el ZIP. */
    private static final class Contado extends FilterInputStream {

        private final Contador contador;
        private final boolean cuenta;

        Contado(InputStream lector, Contador contador, boolean cuenta) {
            super(lector);
            this.contador = contador;
            this.cuenta = cuenta;
        }

        /** Un fallo al leer es del ZIP, no del almacén que está guardando el miembro. */
        @Override
        public int read() {
            try {
                int leido = super.read();
                if (leido >= 0) {
                    contador.sumar(1, cuenta);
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
                    contador.sumar(leidos, cuenta);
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
