package com.veris.conciliacion.core.expresiones;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/** Un valor que maneja el evaluador. Las cifras son siempre {@code BigDecimal}: nunca coma flotante (R-09). */
public sealed interface Valor permits Valor.Texto, Valor.Numero, Valor.Booleano, Valor.Fecha, Valor.Lista, Valor.Nulo {

    TipoValor tipo();

    static Valor texto(String valor) {
        return valor == null ? Nulo.VALOR : new Texto(valor);
    }

    static Valor numero(BigDecimal valor) {
        return valor == null ? Nulo.VALOR : new Numero(valor);
    }

    static Valor fecha(LocalDate valor) {
        return valor == null ? Nulo.VALOR : new Fecha(valor);
    }

    static Valor booleano(boolean valor) {
        return new Booleano(valor);
    }

    static Valor lista(List<Valor> elementos) {
        return new Lista(elementos);
    }

    record Texto(String valor) implements Valor {
        public Texto {
            Objects.requireNonNull(valor, "valor");
        }

        @Override
        public TipoValor tipo() {
            return TipoValor.TEXTO;
        }
    }

    record Numero(BigDecimal valor) implements Valor {
        public Numero {
            Objects.requireNonNull(valor, "valor");
        }

        @Override
        public TipoValor tipo() {
            return TipoValor.NUMERO;
        }
    }

    record Booleano(boolean valor) implements Valor {
        @Override
        public TipoValor tipo() {
            return TipoValor.BOOLEANO;
        }
    }

    record Fecha(LocalDate valor) implements Valor {
        public Fecha {
            Objects.requireNonNull(valor, "valor");
        }

        @Override
        public TipoValor tipo() {
            return TipoValor.FECHA;
        }
    }

    record Lista(List<Valor> elementos) implements Valor {
        public Lista {
            elementos = List.copyOf(elementos);
        }

        @Override
        public TipoValor tipo() {
            return TipoValor.LISTA;
        }
    }

    /** La ausencia de valor: un campo vacío o el literal {@code null}. */
    enum Nulo implements Valor {
        VALOR;

        @Override
        public TipoValor tipo() {
            return TipoValor.NULO;
        }
    }
}
