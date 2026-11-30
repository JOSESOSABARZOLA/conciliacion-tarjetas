package com.veris.conciliacion.core.expresiones;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/** La lista cerrada de funciones de DEC-009, que DEC-061 mantiene. Nada fuera de esta lista compila. */
enum Funcion {
    ULTIMOS_DIGITOS("ultimos_digitos"),
    SUMA("suma"),
    ULTIMO_DIA_HABIL_MES("ultimo_dia_habil_mes"),
    SIGUIENTE_DIA_HABIL("siguiente_dia_habil"),
    PARAMETRO("parametro");

    /** Un mes tiene a lo sumo 31 días: buscar un día hábil más allá indica un calendario sin días hábiles. */
    private static final int DIAS_DE_BUSQUEDA = 31;

    private static final int DIGITOS_MAXIMOS = 64;

    private final String nombre;

    Funcion(String nombre) {
        this.nombre = nombre;
    }

    static Optional<Funcion> de(String nombre) {
        return Arrays.stream(values()).filter(f -> f.nombre.equals(nombre)).findFirst();
    }

    /** Comprueba los argumentos al compilar y da el tipo del resultado. */
    TipoValor comprobar(List<Nodo> argumentos, int posicion) {
        return switch (this) {
            case ULTIMOS_DIGITOS -> {
                aridad(argumentos, 2, posicion);
                tipo(argumentos.get(0), posicion, TipoValor.TEXTO, TipoValor.NUMERO);
                if (!(argumentos.get(1) instanceof Nodo.Literal literal
                        && literal.valor() instanceof Valor.Numero n
                        && esEnteroEntre(n.valor(), 1, DIGITOS_MAXIMOS))) {
                    throw new ExpresionNoValida(
                            nombre + ": el segundo argumento es un número entero fijo, de 1 a " + DIGITOS_MAXIMOS,
                            posicion);
                }
                yield TipoValor.TEXTO;
            }
            case SUMA -> {
                if (argumentos.isEmpty()) {
                    throw new ExpresionNoValida(nombre + " necesita al menos un argumento", posicion);
                }
                argumentos.forEach(a -> tipo(a, posicion, TipoValor.NUMERO));
                yield TipoValor.NUMERO;
            }
            case ULTIMO_DIA_HABIL_MES, SIGUIENTE_DIA_HABIL -> {
                aridad(argumentos, 1, posicion);
                tipo(argumentos.get(0), posicion, TipoValor.FECHA);
                yield TipoValor.FECHA;
            }
            case PARAMETRO -> {
                aridad(argumentos, 1, posicion);
                if (!(argumentos.get(0) instanceof Nodo.Literal literal && literal.valor() instanceof Valor.Texto)) {
                    throw new ExpresionNoValida(nombre + ": la clave es un texto fijo", posicion);
                }
                yield TipoValor.DESCONOCIDO;
            }
        };
    }

    Valor evaluar(List<Nodo> argumentos, Contexto contexto) {
        return switch (this) {
            case ULTIMOS_DIGITOS -> ultimosDigitos(argumentos, contexto);
            case SUMA ->
                throw new EvaluacionFallida(
                        "suma es un agregado y su ámbito está por definir (DEC-061 p. 3): todavía no se evalúa");
            case ULTIMO_DIA_HABIL_MES ->
                fecha(argumentos, contexto)
                        .map(f -> Valor.fecha(habilHaciaAtras(f.withDayOfMonth(f.lengthOfMonth()), contexto)))
                        .orElse(Valor.Nulo.VALOR);
            case SIGUIENTE_DIA_HABIL ->
                fecha(argumentos, contexto)
                        .map(f -> Valor.fecha(habilHaciaAdelante(f.plusDays(1), contexto)))
                        .orElse(Valor.Nulo.VALOR);
            case PARAMETRO -> contexto.parametro(((Valor.Texto) ((Nodo.Literal) argumentos.get(0)).valor()).valor());
        };
    }

    private Valor ultimosDigitos(List<Nodo> argumentos, Contexto contexto) {
        Valor valor = argumentos.get(0).evaluar(contexto);
        int cantidad = ((Valor.Numero) ((Nodo.Literal) argumentos.get(1)).valor())
                .valor()
                .intValueExact();
        String texto = switch (valor) {
            case Valor.Texto t -> t.valor();
            case Valor.Numero n -> n.valor().toPlainString();
            case Valor.Nulo nulo -> null;
            default -> throw new EvaluacionFallida(nombre + " necesita un texto o una cifra y recibió " + valor.tipo());
        };
        if (texto == null) {
            return Valor.Nulo.VALOR;
        }
        return Valor.texto(texto.length() <= cantidad ? texto : texto.substring(texto.length() - cantidad));
    }

    private Optional<LocalDate> fecha(List<Nodo> argumentos, Contexto contexto) {
        Valor valor = argumentos.get(0).evaluar(contexto);
        if (valor instanceof Valor.Fecha fecha) {
            return Optional.of(fecha.valor());
        }
        if (valor == Valor.Nulo.VALOR) {
            return Optional.empty();
        }
        throw new EvaluacionFallida(nombre + " necesita una fecha y recibió " + valor.tipo());
    }

    private LocalDate habilHaciaAtras(LocalDate desde, Contexto contexto) {
        LocalDate dia = desde;
        for (int i = 0; i <= DIAS_DE_BUSQUEDA; i++, dia = dia.minusDays(1)) {
            if (contexto.esDiaHabil(dia)) {
                return dia;
            }
        }
        throw new EvaluacionFallida(nombre + ": el calendario no tiene días hábiles en el mes");
    }

    private LocalDate habilHaciaAdelante(LocalDate desde, Contexto contexto) {
        LocalDate dia = desde;
        for (int i = 0; i <= DIAS_DE_BUSQUEDA; i++, dia = dia.plusDays(1)) {
            if (contexto.esDiaHabil(dia)) {
                return dia;
            }
        }
        throw new EvaluacionFallida(nombre + ": el calendario no tiene días hábiles en un mes");
    }

    private void aridad(List<Nodo> argumentos, int esperados, int posicion) {
        if (argumentos.size() != esperados) {
            throw new ExpresionNoValida(
                    nombre + " recibe " + esperados + " argumento" + (esperados == 1 ? "" : "s") + " y tiene "
                            + argumentos.size(),
                    posicion);
        }
    }

    private void tipo(Nodo argumento, int posicion, TipoValor... admitidos) {
        TipoValor tipo = argumento.tipo();
        if (tipo != TipoValor.DESCONOCIDO
                && tipo != TipoValor.NULO
                && !List.of(admitidos).contains(tipo)) {
            throw new ExpresionNoValida(
                    nombre + " no admite un argumento de tipo " + tipo + ": admite " + List.of(admitidos), posicion);
        }
    }

    private static boolean esEnteroEntre(BigDecimal valor, int minimo, int maximo) {
        return valor.stripTrailingZeros().scale() <= 0
                && valor.compareTo(BigDecimal.valueOf(minimo)) >= 0
                && valor.compareTo(BigDecimal.valueOf(maximo)) <= 0;
    }
}
