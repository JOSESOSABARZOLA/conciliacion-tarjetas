package com.veris.conciliacion.core.expresiones;

import com.veris.conciliacion.core.expresiones.Lexico.Clase;
import com.veris.conciliacion.core.expresiones.Lexico.Token;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Analiza una expresión por descenso recursivo y comprueba los tipos al construir cada nodo (DEC-061). De menor a mayor
 * precedencia: {@code or}, {@code and}, {@code not}, comparación e {@code in} (sin encadenar), {@code + -}, {@code *},
 * el signo menos y lo primario (literal, lista, campo, función o paréntesis).
 */
final class Sintactico {

    static final int PROFUNDIDAD_MAXIMA = 32;

    private static final Set<String> COMPARADORES = Set.of("==", "!=", "<", "<=", ">", ">=");
    private static final Set<String> ORDEN = Set.of("<", "<=", ">", ">=");
    private static final String IN = "in";

    private final List<Token> tokens;
    private final Map<String, TipoValor> campos;
    private int actual;
    private int profundidad;

    private Sintactico(List<Token> tokens, Map<String, TipoValor> campos) {
        this.tokens = tokens;
        this.campos = campos;
    }

    static Nodo analizar(String fuente, Map<String, TipoValor> campos) {
        Sintactico sintactico = new Sintactico(Lexico.tokens(fuente), campos);
        Nodo raiz = sintactico.disyuncion();
        Token resto = sintactico.ver();
        if (resto.clase() != Clase.FIN) {
            throw new ExpresionNoValida("Sobra '" + resto.texto() + "'", resto.posicion());
        }
        return raiz;
    }

    private Nodo disyuncion() {
        entrar();
        Nodo nodo = conjuncion();
        while (esPalabra("or")) {
            Token operador = avanzar();
            nodo = new Nodo.Logico(false, logico(nodo, operador), logico(conjuncion(), operador));
        }
        salir();
        return nodo;
    }

    private Nodo conjuncion() {
        Nodo nodo = negacion();
        while (esPalabra("and")) {
            Token operador = avanzar();
            nodo = new Nodo.Logico(true, logico(nodo, operador), logico(negacion(), operador));
        }
        return nodo;
    }

    private Nodo negacion() {
        if (esPalabra("not")) {
            Token operador = avanzar();
            entrar();
            Nodo operando = logico(negacion(), operador);
            salir();
            return new Nodo.No(operando);
        }
        return comparacion();
    }

    private Nodo comparacion() {
        Nodo izquierdo = suma();
        Token siguiente = ver();
        if (siguiente.clase() == Clase.SIMBOLO && COMPARADORES.contains(siguiente.texto())) {
            avanzar();
            Nodo derecho = suma();
            comprobarComparables(siguiente, izquierdo, derecho);
            return new Nodo.Comparacion(siguiente.texto(), izquierdo, derecho);
        }
        if (esPalabra(IN)) {
            avanzar();
            Nodo lista = suma();
            if (!TipoValor.LISTA.admite(lista.tipo())) {
                throw new ExpresionNoValida("'in' necesita una lista a la derecha", siguiente.posicion());
            }
            return new Nodo.Pertenencia(izquierdo, lista);
        }
        return izquierdo;
    }

    private Nodo suma() {
        Nodo nodo = producto();
        while (esSimbolo("+") || esSimbolo("-")) {
            Token operador = avanzar();
            nodo = new Nodo.Aritmetica(operador.texto().charAt(0), cifra(nodo, operador), cifra(producto(), operador));
        }
        return nodo;
    }

    private Nodo producto() {
        Nodo nodo = unario();
        while (esSimbolo("*")) {
            Token operador = avanzar();
            nodo = new Nodo.Aritmetica('*', cifra(nodo, operador), cifra(unario(), operador));
        }
        return nodo;
    }

    private Nodo unario() {
        if (esSimbolo("-")) {
            Token operador = avanzar();
            entrar();
            Nodo operando = cifra(unario(), operador);
            salir();
            return operando instanceof Nodo.Literal literal && literal.valor() instanceof Valor.Numero n
                    ? new Nodo.Literal(Valor.numero(n.valor().negate()))
                    : new Nodo.Negativo(operando);
        }
        return primario();
    }

    private Nodo primario() {
        Token token = avanzar();
        return switch (token.clase()) {
            case NUMERO -> new Nodo.Literal(Valor.numero(new BigDecimal(token.texto())));
            case TEXTO -> new Nodo.Literal(Valor.texto(token.texto()));
            case IDENTIFICADOR -> identificador(token);
            case SIMBOLO -> simbolo(token);
            case FIN -> throw new ExpresionNoValida("La expresión termina antes de tiempo", token.posicion());
        };
    }

    private Nodo identificador(Token token) {
        switch (token.texto()) {
            case "true":
                return new Nodo.Literal(Valor.booleano(true));
            case "false":
                return new Nodo.Literal(Valor.booleano(false));
            case "null":
                return new Nodo.Literal(Valor.Nulo.VALOR);
            case "and", "or", "not", "in":
                throw new ExpresionNoValida("Falta un valor antes de '" + token.texto() + "'", token.posicion());
            default:
                break;
        }
        if (esSimbolo("(")) {
            return llamada(token);
        }
        TipoValor tipo = campos.get(token.texto());
        if (tipo == null) {
            throw new ExpresionNoValida("'" + token.texto() + "' no es un campo canónico", token.posicion());
        }
        return new Nodo.Campo(token.texto(), tipo);
    }

    private Nodo llamada(Token nombre) {
        Funcion funcion = Funcion.de(nombre.texto())
                .orElseThrow(() -> new ExpresionNoValida(
                        "'" + nombre.texto() + "' no está en la lista de funciones (DEC-009, DEC-061)",
                        nombre.posicion()));
        avanzar();
        List<Nodo> argumentos = new ArrayList<>();
        if (!esSimbolo(")")) {
            do {
                argumentos.add(disyuncion());
            } while (esSimbolo(",") && avanzar() != null);
        }
        esperar(")");
        return new Nodo.Llamada(funcion, argumentos, funcion.comprobar(argumentos, nombre.posicion()));
    }

    private Nodo simbolo(Token token) {
        if ("(".equals(token.texto())) {
            Nodo interior = disyuncion();
            esperar(")");
            return interior;
        }
        if ("[".equals(token.texto())) {
            return lista(token);
        }
        throw new ExpresionNoValida("No se esperaba '" + token.texto() + "'", token.posicion());
    }

    /** Una lista de literales: {@code ['a', 'b']}. */
    private Nodo lista(Token apertura) {
        List<Valor> elementos = new ArrayList<>();
        if (!esSimbolo("]")) {
            do {
                Nodo elemento = unario();
                if (!(elemento instanceof Nodo.Literal literal) || literal.valor() instanceof Valor.Lista) {
                    throw new ExpresionNoValida("Una lista solo admite valores fijos", apertura.posicion());
                }
                elementos.add(literal.valor());
            } while (esSimbolo(",") && avanzar() != null);
        }
        esperar("]");
        return new Nodo.Literal(Valor.lista(elementos));
    }

    private void comprobarComparables(Token operador, Nodo izquierdo, Nodo derecho) {
        TipoValor a = izquierdo.tipo();
        TipoValor b = derecho.tipo();
        boolean conNulo = a == TipoValor.NULO || b == TipoValor.NULO;
        if (ORDEN.contains(operador.texto())) {
            boolean ordenables = (TipoValor.NUMERO.admite(a) && TipoValor.NUMERO.admite(b))
                    || (TipoValor.FECHA.admite(a) && TipoValor.FECHA.admite(b));
            if (conNulo || !ordenables) {
                throw new ExpresionNoValida(
                        "'" + operador.texto() + "' compara cifras o fechas, no " + a + " con " + b,
                        operador.posicion());
            }
        } else if (!conNulo && !a.admite(b)) {
            throw new ExpresionNoValida(
                    "'" + operador.texto() + "' compara " + a + " con " + b + ": no son comparables",
                    operador.posicion());
        }
    }

    private static Nodo logico(Nodo nodo, Token operador) {
        if (!TipoValor.BOOLEANO.admite(nodo.tipo())) {
            throw new ExpresionNoValida(
                    "'" + operador.texto() + "' necesita verdadero o falso, no " + nodo.tipo(), operador.posicion());
        }
        return nodo;
    }

    private static Nodo cifra(Nodo nodo, Token operador) {
        if (!TipoValor.NUMERO.admite(nodo.tipo())) {
            throw new ExpresionNoValida(
                    "'" + operador.texto() + "' necesita una cifra, no " + nodo.tipo(), operador.posicion());
        }
        return nodo;
    }

    private void entrar() {
        if (++profundidad > PROFUNDIDAD_MAXIMA) {
            throw new ExpresionNoValida(
                    "La expresión anida más de " + PROFUNDIDAD_MAXIMA + " niveles", ver().posicion());
        }
    }

    private void salir() {
        profundidad--;
    }

    private void esperar(String simbolo) {
        Token token = avanzar();
        if (token.clase() != Clase.SIMBOLO || !simbolo.equals(token.texto())) {
            throw new ExpresionNoValida("Se esperaba '" + simbolo + "'", token.posicion());
        }
    }

    private boolean esSimbolo(String simbolo) {
        Token token = ver();
        return token.clase() == Clase.SIMBOLO && simbolo.equals(token.texto());
    }

    private boolean esPalabra(String palabra) {
        Token token = ver();
        return token.clase() == Clase.IDENTIFICADOR && palabra.equals(token.texto());
    }

    private Token ver() {
        return tokens.get(actual);
    }

    private Token avanzar() {
        Token token = tokens.get(actual);
        if (token.clase() != Clase.FIN) {
            actual++;
        }
        return token;
    }
}
