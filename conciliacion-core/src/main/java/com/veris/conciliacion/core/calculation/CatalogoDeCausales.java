package com.veris.conciliacion.core.calculation;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * El catálogo de causales de rechazo de un liquidador, tal como lo entrega (calculos.rechazos.catalogo_causales de su
 * pack; HU-035; AP-280). Explica la causal de un vale rechazado: si el rechazo se decide o no lo dice la condición del
 * pack ({@link ReglaDeRechazo}), no el catálogo.
 *
 * @param causales las causales por su código normalizado, en el orden del catálogo
 */
public record CatalogoDeCausales(Map<String, Causal> causales) {

    private static final Pattern NUMERO = Pattern.compile("[0-9]+");
    private static final Pattern CON_CONTENIDO = Pattern.compile(".*[\\p{L}\\p{N}].*");

    /**
     * Una causal del catálogo, con los textos del liquidador sin reescribir (D2 de AP-280).
     *
     * @param codigo el código, normalizado
     * @param descripcion la descripción
     * @param abreviada la descripción abreviada, si la trae
     */
    public record Causal(String codigo, String descripcion, String abreviada) {

        /** Si la descripción dice algo: una sin letras ni números, como «.», no describe la causal (D3 de AP-280). */
        public boolean tieneDescripcion() {
            return descripcion != null && CON_CONTENIDO.matcher(descripcion).matches();
        }
    }

    public CatalogoDeCausales {
        causales = Collections.unmodifiableMap(new LinkedHashMap<>(causales));
    }

    /**
     * @throws IllegalArgumentException si dos causales tienen el mismo código normalizado, cosa que V1 ya impide en un
     *     pack habilitado
     */
    public static CatalogoDeCausales de(List<Causal> lista) {
        Map<String, Causal> porCodigo = new LinkedHashMap<>();
        for (Causal causal : lista) {
            String codigo = normalizar(causal.codigo());
            if (porCodigo.putIfAbsent(codigo, new Causal(codigo, causal.descripcion(), causal.abreviada())) != null) {
                throw new IllegalArgumentException("La causal " + codigo + " está repetida en el catálogo");
            }
        }
        return new CatalogoDeCausales(porCodigo);
    }

    /** La causal de un código, como venga en el archivo («28», « 28 », «028»). */
    public Optional<Causal> buscar(String codigo) {
        return codigo == null ? Optional.empty() : Optional.ofNullable(causales.get(normalizar(codigo)));
    }

    /**
     * El código sin espacios y, si es un número, sin ceros a la izquierda: la celda numérica del archivo y el catálogo
     * escriben igual un mismo código.
     */
    public static String normalizar(String codigo) {
        String limpio = codigo.strip();
        if (!NUMERO.matcher(limpio).matches()) {
            return limpio;
        }
        String sinCeros = limpio.replaceFirst("^0+", "");
        return sinCeros.isEmpty() ? "0" : sinCeros;
    }
}
