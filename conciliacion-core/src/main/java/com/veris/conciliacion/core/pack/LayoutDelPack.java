package com.veris.conciliacion.core.pack;

import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Lo que la ingesta necesita saber de un layout: su rol y el patrón de nombre de sus archivos. Las demás partes del
 * layout se añaden con la normalización (pieza 4).
 *
 * @param ruta archivo del layout dentro del pack, como {@code layouts/sftp-liquidacion.yaml}
 * @param id identificador del layout
 * @param rol qué insumo describe
 * @param patronNombre patrón de nombre con comodines {@code *} y {@code ?}; vacío si el pack no lo da o está
 *     {@code POR_CONFIRMAR}
 */
public record LayoutDelPack(String ruta, String id, RolLayout rol, Optional<String> patronNombre) {

    private static final String POR_CONFIRMAR = "POR_CONFIRMAR";

    public LayoutDelPack {
        Objects.requireNonNull(ruta, "ruta");
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(rol, "rol");
        patronNombre = patronNombre.filter(patron -> !patron.isBlank() && !POR_CONFIRMAR.equals(patron));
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
