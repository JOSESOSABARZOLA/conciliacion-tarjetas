package com.veris.conciliacion.core.exporterp;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * El texto contable de un sobrante, con la plantilla de su pack (RB-23): cada {@code {campo}} se sustituye por el valor
 * del campo canónico del vale; el que el vale no trae queda fuera, sin dejar espacios de más.
 */
public final class TextoDeSobrante {

    private static final Pattern CAMPO = Pattern.compile("\\{([a-z][a-z0-9_]*)}");
    private static final Pattern ESPACIOS = Pattern.compile("\\s+");

    private TextoDeSobrante() {}

    /**
     * @param plantilla la del pack, p. ej. {@code "SOBRANTE {numero_liquidacion} {lote}"}
     * @param valores los campos canónicos del vale; uno ausente o vacío no se escribe
     */
    public static String de(String plantilla, Map<String, String> valores) {
        Matcher campo = CAMPO.matcher(plantilla);
        StringBuilder texto = new StringBuilder();
        while (campo.find()) {
            String valor = valores.getOrDefault(campo.group(1), "");
            campo.appendReplacement(texto, Matcher.quoteReplacement(valor == null ? "" : valor.strip()));
        }
        campo.appendTail(texto);
        return ESPACIOS.matcher(texto.toString().strip()).replaceAll(" ");
    }
}
