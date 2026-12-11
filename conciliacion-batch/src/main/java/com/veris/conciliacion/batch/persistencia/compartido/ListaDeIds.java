package com.veris.conciliacion.batch.persistencia.compartido;

import java.util.Collection;

/**
 * Una lista de ids como un único parámetro {@code bigint[]}, para usarla con
 * {@code columna = ANY(CAST(:ids AS bigint[]))}.
 *
 * <p>{@code IN (:ids)} se expande en un parámetro por elemento, y el protocolo de PostgreSQL admite como máximo 65.535
 * por sentencia: con más ids la consulta no se puede enviar y la corrida falla (REN-20; AP-336). Un arreglo es un solo
 * parámetro, sin ese límite. PostgreSQL trata los dos igual: {@code IN (lista)} se convierte en
 * {@code = ANY(ARRAY[lista])}.
 *
 * <p>Sirve para las listas que crecen con el volumen: vales, cuentas por cobrar, movimientos, cruces y errores. Las de
 * archivos, liquidaciones o estados son cortas y siguen con {@code IN}.
 */
public final class ListaDeIds {

    private ListaDeIds() {}

    /** Los ids como arreglo: Spring JDBC lo envía como un solo parámetro, no lo expande como a una colección. */
    public static Long[] comoArreglo(Collection<Long> ids) {
        return ids.toArray(Long[]::new);
    }
}
