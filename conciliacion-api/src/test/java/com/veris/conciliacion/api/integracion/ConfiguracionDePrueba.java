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

    private ConfiguracionDePrueba() {}
}
