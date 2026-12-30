package com.veris.conciliacion.core.parsing;

import java.util.Map;

/** Los campos canónicos con las palabras de la pantalla, para los motivos que lee la analista (AP-541). */
final class NombresDeCampos {

    private static final Map<String, String> NOMBRES = Map.of(
            "valor_total", "valor total",
            "comision", "comisión",
            "valor_pago", "valor a pagar",
            "fecha_vale", "fecha del vale",
            "numero_liquidacion", "número de liquidación");

    private NombresDeCampos() {}

    /** El nombre del campo en palabras; uno que no está en la lista queda como en el pack. */
    static String de(String campo) {
        return NOMBRES.getOrDefault(campo, campo);
    }

    /** Una fórmula del pack con los nombres en palabras: «valor total = comisión + valor a pagar». */
    static String enLaFormula(String expresion) {
        String texto = expresion.replace("==", "=");
        for (Map.Entry<String, String> nombre : NOMBRES.entrySet()) {
            texto = texto.replaceAll("\\b" + nombre.getKey() + "\\b", nombre.getValue());
        }
        return texto;
    }
}
