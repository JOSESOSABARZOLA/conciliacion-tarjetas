package com.veris.conciliacion.api.integracion;

/**
 * Las propiedades obligatorias que no son de la base de datos, iguales en todas las pruebas que arrancan la
 * aplicación. Las pruebas no usan perfil (P-04): cada una declara lo que necesita.
 */
public final class ConfiguracionDePrueba {

    /** Los packs reales del repositorio, vistos desde el módulo {@code conciliacion-api}. */
    public static final String RUTA_PACKS = "../config";

    public static final String COMMIT_PACKS = "prueba-de-integracion";

    public static final String ALMACEN = "conciliacion.almacen.ruta=target/almacen-prueba";
    public static final String PACKS_RUTA = "conciliacion.packs.ruta=" + RUTA_PACKS;
    public static final String PACKS_COMMIT = "conciliacion.packs.commit=" + COMMIT_PACKS;

    /** Límites de los archivos de entrada (AP-188, decisión 5), pequeños para que los casos maliciosos sean baratos. */
    public static final long TAMANO_MAXIMO = 1_048_576L;

    public static final int MIEMBROS_MAXIMOS = 16;
    public static final long DESCOMPRIMIDO_MAXIMO = 4_194_304L;
    public static final int RELACION_MAXIMA = 100;

    public static final String ENTRADA_TAMANO = "conciliacion.entrada.tamano=" + TAMANO_MAXIMO;
    public static final String ENTRADA_FILAS = "conciliacion.entrada.filas=65536";
    public static final String ENTRADA_MIEMBROS = "conciliacion.entrada.zip.miembros=" + MIEMBROS_MAXIMOS;
    public static final String ENTRADA_DESCOMPRIMIDO = "conciliacion.entrada.zip.descomprimido=" + DESCOMPRIMIDO_MAXIMO;
    public static final String ENTRADA_RELACION = "conciliacion.entrada.zip.relacion=" + RELACION_MAXIMA;

    /** Bloques pequeños, para que la entrega sintética de 19 vales se escriba en varias transacciones (AP-191). */
    public static final String CORRIDA_BLOQUE = "conciliacion.corrida.bloque=7";

    private ConfiguracionDePrueba() {}
}
