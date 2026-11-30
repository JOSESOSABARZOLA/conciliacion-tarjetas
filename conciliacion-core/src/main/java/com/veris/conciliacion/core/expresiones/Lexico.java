package com.veris.conciliacion.core.expresiones;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Parte el texto de una expresión en piezas. Lo que no reconoce es un error con su posición. */
final class Lexico {

    enum Clase {
        IDENTIFICADOR,
        NUMERO,
        TEXTO,
        SIMBOLO,
        FIN
    }

    record Token(Clase clase, String texto, int posicion) {}

    private static final Set<String> SIMBOLOS_DOBLES = Set.of("==", "!=", "<=", ">=");
    private static final String SIMBOLOS_SIMPLES = "<>+-*()[],";

    private final String fuente;
    private final List<Token> tokens = new ArrayList<>();
    private int i;

    private Lexico(String fuente) {
        this.fuente = fuente;
    }

    static List<Token> tokens(String fuente) {
        Lexico lexico = new Lexico(fuente);
        lexico.recorrer();
        return List.copyOf(lexico.tokens);
    }

    private void recorrer() {
        while (i < fuente.length()) {
            char c = fuente.charAt(i);
            if (Character.isWhitespace(c)) {
                i++;
            } else if (c == '\'') {
                texto();
            } else if (esDigito(c)) {
                numero();
            } else if (esInicioDeIdentificador(c)) {
                identificador();
            } else {
                simbolo();
            }
        }
        tokens.add(new Token(Clase.FIN, "", fuente.length()));
    }

    private void texto() {
        int inicio = i++;
        StringBuilder valor = new StringBuilder();
        while (i < fuente.length()) {
            char c = fuente.charAt(i++);
            if (c != '\'') {
                valor.append(c);
            } else if (i < fuente.length() && fuente.charAt(i) == '\'') {
                valor.append('\'');
                i++;
            } else {
                tokens.add(new Token(Clase.TEXTO, valor.toString(), inicio));
                return;
            }
        }
        throw new ExpresionNoValida("Falta la comilla que cierra el texto", inicio);
    }

    private void numero() {
        int inicio = i;
        while (i < fuente.length() && esDigito(fuente.charAt(i))) {
            i++;
        }
        if (i + 1 < fuente.length() && fuente.charAt(i) == '.' && esDigito(fuente.charAt(i + 1))) {
            i++;
            while (i < fuente.length() && esDigito(fuente.charAt(i))) {
                i++;
            }
        }
        tokens.add(new Token(Clase.NUMERO, fuente.substring(inicio, i), inicio));
    }

    private void identificador() {
        int inicio = i;
        while (i < fuente.length() && (esInicioDeIdentificador(fuente.charAt(i)) || esDigito(fuente.charAt(i)))) {
            i++;
        }
        tokens.add(new Token(Clase.IDENTIFICADOR, fuente.substring(inicio, i), inicio));
    }

    private void simbolo() {
        if (i + 1 < fuente.length() && SIMBOLOS_DOBLES.contains(fuente.substring(i, i + 2))) {
            tokens.add(new Token(Clase.SIMBOLO, fuente.substring(i, i + 2), i));
            i += 2;
        } else if (SIMBOLOS_SIMPLES.indexOf(fuente.charAt(i)) >= 0) {
            tokens.add(new Token(Clase.SIMBOLO, String.valueOf(fuente.charAt(i)), i));
            i++;
        } else {
            throw new ExpresionNoValida("Carácter no admitido: '" + fuente.charAt(i) + "'", i);
        }
    }

    private static boolean esDigito(char c) {
        return c >= '0' && c <= '9';
    }

    /** Los nombres canónicos van en minúsculas, con guion bajo (DEC-011). */
    private static boolean esInicioDeIdentificador(char c) {
        return (c >= 'a' && c <= 'z') || c == '_';
    }
}
