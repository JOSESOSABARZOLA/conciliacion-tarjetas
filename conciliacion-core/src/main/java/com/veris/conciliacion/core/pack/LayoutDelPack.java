package com.veris.conciliacion.core.pack;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Lo que se sabe de un layout fuera de su lectura: su rol, el patrón de nombre de sus archivos y sus campos en orden.
 * Las transformaciones, los filtros y los derivados se añaden con la normalización (pieza 4).
 *
 * @param ruta archivo del layout dentro del pack, como {@code layouts/sftp-liquidacion.yaml}
 * @param id identificador del layout
 * @param rol qué insumo describe
 * @param patronNombre patrón de nombre con comodines {@code *} y {@code ?}; vacío si el pack no lo da o está
 *     {@code POR_CONFIRMAR}
 * @param campos las columnas del archivo, en el orden del layout
 */
public record LayoutDelPack(
        String ruta, String id, RolLayout rol, Optional<String> patronNombre, List<CampoDelLayout> campos) {

    private static final String POR_CONFIRMAR = "POR_CONFIRMAR";

    /**
     * Una columna del archivo.
     *
     * @param origen nombre de la columna en el archivo; {@code POR_CONFIRMAR} si la fuente no lo da
     * @param destino campo canónico, o {@code ignorar}
     * @param tipo tipo del campo en el layout ({@code string}, {@code decimal}, {@code fecha}…)
     */
    public record CampoDelLayout(String origen, String destino, String tipo) {

        /** Si la fuente da el nombre de la columna. */
        public boolean origenConocido() {
            return !POR_CONFIRMAR.equals(origen);
        }
    }

    public LayoutDelPack {
        Objects.requireNonNull(ruta, "ruta");
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(rol, "rol");
        patronNombre = patronNombre.filter(patron -> !patron.isBlank() && !POR_CONFIRMAR.equals(patron));
        campos = List.copyOf(campos);
    }

    /**
     * Si un nombre de archivo cumple el patrón, sin distinguir mayúsculas. Sin patrón, ningún nombre lo cumple: el
     * nombre es solo un dato y nunca se adivina el layout.
     */
    public boolean admiteNombre(String nombre) {
        return patronNombre
                .map(LayoutDelPack::comoExpresionRegular)
                .map(patron -> patron.matcher(nombre).matches())
                .orElse(false);
    }

    private static Pattern comoExpresionRegular(String patron) {
        StringBuilder regex = new StringBuilder();
        patron.codePoints().forEach(c -> {
            switch (c) {
                case '*' -> regex.append(".*");
                case '?' -> regex.append('.');
                default -> regex.append(Pattern.quote(Character.toString(c)));
            }
        });
        return Pattern.compile(regex.toString(), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }
}
