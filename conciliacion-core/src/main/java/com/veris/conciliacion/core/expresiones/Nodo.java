package com.veris.conciliacion.core.expresiones;

import java.math.BigDecimal;
import java.util.List;

/** Un nodo del árbol de una expresión compilada. Cada nodo conoce su tipo y sabe evaluarse. */
sealed interface Nodo
        permits Nodo.Literal,
                Nodo.Campo,
                Nodo.No,
                Nodo.Negativo,
                Nodo.Logico,
                Nodo.Comparacion,
                Nodo.Pertenencia,
                Nodo.Aritmetica,
                Nodo.Llamada {

    TipoValor tipo();

    Valor evaluar(Contexto contexto);

    /** Un valor fijo: texto, número, booleano, nulo o lista de literales. */
    record Literal(Valor valor) implements Nodo {
        @Override
        public TipoValor tipo() {
            return valor.tipo();
        }

        @Override
        public Valor evaluar(Contexto contexto) {
            return valor;
        }

        boolean esNulo() {
            return valor == Valor.Nulo.VALOR;
        }
    }

    /** Un campo canónico del registro. */
    record Campo(String nombre, TipoValor tipo) implements Nodo {
        @Override
        public Valor evaluar(Contexto contexto) {
            return contexto.campo(nombre);
        }
    }

    /** {@code not}: un nulo sigue siendo nulo y, como condición, no se cumple. */
    record No(Nodo operando) implements Nodo {
        @Override
        public TipoValor tipo() {
            return TipoValor.BOOLEANO;
        }

        @Override
        public Valor evaluar(Contexto contexto) {
            Valor valor = operando.evaluar(contexto);
            return valor == Valor.Nulo.VALOR ? valor : Valor.booleano(!booleano(valor, "not"));
        }
    }

    /** El signo menos delante de una cifra. */
    record Negativo(Nodo operando) implements Nodo {
        @Override
        public TipoValor tipo() {
            return TipoValor.NUMERO;
        }

        @Override
        public Valor evaluar(Contexto contexto) {
            return Valor.numero(cifra(operando.evaluar(contexto), "-").negate());
        }
    }

    /** {@code and} y {@code or}, con cortocircuito. Un operando nulo cuenta como falso. */
    record Logico(boolean conjuncion, Nodo izquierdo, Nodo derecho) implements Nodo {
        @Override
        public TipoValor tipo() {
            return TipoValor.BOOLEANO;
        }

        @Override
        public Valor evaluar(Contexto contexto) {
            boolean primero = verdadero(izquierdo.evaluar(contexto));
            if (conjuncion != primero) {
                return Valor.booleano(primero);
            }
            return Valor.booleano(verdadero(derecho.evaluar(contexto)));
        }

        private boolean verdadero(Valor valor) {
            return valor != Valor.Nulo.VALOR && booleano(valor, conjuncion ? "and" : "or");
        }
    }

    /**
     * {@code == != < <= > >=}. Las cifras se comparan con {@code compareTo}, así que {@code 1.0 == 1.00}. Comparar con
     * un valor vacío da falso, salvo que se compare con el literal {@code null} (DEC-061 p. 4).
     */
    record Comparacion(String operador, Nodo izquierdo, Nodo derecho) implements Nodo {
        @Override
        public TipoValor tipo() {
            return TipoValor.BOOLEANO;
        }

        @Override
        public Valor evaluar(Contexto contexto) {
            Valor a = izquierdo.evaluar(contexto);
            Valor b = derecho.evaluar(contexto);
            if (esLiteralNulo(izquierdo) || esLiteralNulo(derecho)) {
                boolean ambosNulos = a == Valor.Nulo.VALOR && b == Valor.Nulo.VALOR;
                return Valor.booleano("==".equals(operador) == ambosNulos);
            }
            if (a == Valor.Nulo.VALOR || b == Valor.Nulo.VALOR) {
                return Valor.booleano(false);
            }
            return switch (operador) {
                case "==" -> Valor.booleano(iguales(a, b));
                case "!=" -> Valor.booleano(!iguales(a, b));
                default -> Valor.booleano(ordenar(a, b));
            };
        }

        private boolean ordenar(Valor a, Valor b) {
            int orden;
            if (a instanceof Valor.Numero x && b instanceof Valor.Numero y) {
                orden = x.valor().compareTo(y.valor());
            } else if (a instanceof Valor.Fecha x && b instanceof Valor.Fecha y) {
                orden = x.valor().compareTo(y.valor());
            } else {
                throw new EvaluacionFallida("'" + operador + "' compara " + a.tipo() + " con " + b.tipo());
            }
            return switch (operador) {
                case "<" -> orden < 0;
                case "<=" -> orden <= 0;
                case ">" -> orden > 0;
                default -> orden >= 0;
            };
        }

        private static boolean esLiteralNulo(Nodo nodo) {
            return nodo instanceof Literal literal && literal.esNulo();
        }
    }

    /** {@code in}: si el valor está en la lista. Un valor vacío no está en ninguna. */
    record Pertenencia(Nodo elemento, Nodo lista) implements Nodo {
        @Override
        public TipoValor tipo() {
            return TipoValor.BOOLEANO;
        }

        @Override
        public Valor evaluar(Contexto contexto) {
            Valor valor = elemento.evaluar(contexto);
            Valor conjunto = lista.evaluar(contexto);
            if (!(conjunto instanceof Valor.Lista elementos)) {
                throw new EvaluacionFallida("'in' necesita una lista y recibió " + conjunto.tipo());
            }
            return Valor.booleano(
                    valor != Valor.Nulo.VALOR && elementos.elementos().stream().anyMatch(e -> iguales(valor, e)));
        }
    }

    /** {@code + - *} exactos con {@code BigDecimal}, sin redondeo y sin división (DEC-061 p. 4). */
    record Aritmetica(char operador, Nodo izquierdo, Nodo derecho) implements Nodo {
        @Override
        public TipoValor tipo() {
            return TipoValor.NUMERO;
        }

        @Override
        public Valor evaluar(Contexto contexto) {
            String simbolo = String.valueOf(operador);
            BigDecimal a = cifra(izquierdo.evaluar(contexto), simbolo);
            BigDecimal b = cifra(derecho.evaluar(contexto), simbolo);
            return Valor.numero(
                    switch (operador) {
                        case '+' -> a.add(b);
                        case '-' -> a.subtract(b);
                        default -> a.multiply(b);
                    });
        }
    }

    /** Una función de la lista cerrada. */
    record Llamada(Funcion funcion, List<Nodo> argumentos, TipoValor tipo) implements Nodo {
        public Llamada {
            argumentos = List.copyOf(argumentos);
        }

        @Override
        public Valor evaluar(Contexto contexto) {
            return funcion.evaluar(argumentos, contexto);
        }
    }

    private static boolean iguales(Valor a, Valor b) {
        if (a instanceof Valor.Numero x && b instanceof Valor.Numero y) {
            return x.valor().compareTo(y.valor()) == 0;
        }
        return a.equals(b);
    }

    private static boolean booleano(Valor valor, String operador) {
        if (valor instanceof Valor.Booleano booleano) {
            return booleano.valor();
        }
        throw new EvaluacionFallida("'" + operador + "' necesita verdadero o falso y recibió " + valor.tipo());
    }

    private static BigDecimal cifra(Valor valor, String operador) {
        if (valor instanceof Valor.Numero numero) {
            return numero.valor();
        }
        if (valor == Valor.Nulo.VALOR) {
            throw new EvaluacionFallida("'" + operador + "' con un campo vacío: el registro no se calcula a medias");
        }
        throw new EvaluacionFallida("'" + operador + "' necesita una cifra y recibió " + valor.tipo());
    }
}
