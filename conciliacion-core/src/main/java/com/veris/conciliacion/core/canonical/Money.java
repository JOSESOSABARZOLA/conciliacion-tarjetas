package com.veris.conciliacion.core.canonical;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Un importe en dólares, siempre con exactamente 2 decimales (RNF-040; ENGINEERING_PRINCIPLES §3). Nunca se crea
 * desde una cifra en coma flotante: desde texto o desde un {@code BigDecimal}, y cualquier redondeo lleva su modo
 * explícito.
 *
 * @param valor el importe, con escala 2
 */
public record Money(BigDecimal valor) implements Comparable<Money> {

    public static final int ESCALA = 2;
    public static final Money CERO = new Money(BigDecimal.ZERO.setScale(ESCALA));

    /** Un importe escrito como texto: signo opcional, dígitos y, si los hay, decimales con punto. */
    private static final Pattern TEXTO = Pattern.compile("-?[0-9]+(\\.[0-9]+)?");

    public Money {
        Objects.requireNonNull(valor, "valor");
        if (valor.scale() != ESCALA) {
            throw new IllegalArgumentException(
                    "Un importe lleva exactamente " + ESCALA + " decimales: usa Money.de o Money.redondeado");
        }
    }

    /**
     * Desde texto, como llega en el JSON o en un archivo ya convertido: {@code "10.5"} es 10,50.
     *
     * @throws IllegalArgumentException si no es una cifra con punto decimal o si tiene más de 2 decimales
     */
    public static Money de(String texto) {
        Objects.requireNonNull(texto, "texto");
        if (!TEXTO.matcher(texto).matches()) {
            throw new IllegalArgumentException(
                    "'" + texto + "' no es un importe: se escribe con dígitos y punto decimal");
        }
        return exacto(new BigDecimal(texto));
    }

    /**
     * Sin redondear: el valor no puede tener más de 2 decimales distintos de cero.
     *
     * @throws IllegalArgumentException si los tiene
     */
    public static Money exacto(BigDecimal valor) {
        Objects.requireNonNull(valor, "valor");
        try {
            return new Money(valor.setScale(ESCALA, RoundingMode.UNNECESSARY));
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException(
                    "El importe " + valor.toPlainString() + " tiene más de " + ESCALA + " decimales", e);
        }
    }

    /** Redondeado a 2 decimales con el modo que diga la regla. */
    public static Money redondeado(BigDecimal valor, RoundingMode modo) {
        Objects.requireNonNull(modo, "modo");
        return new Money(valor.setScale(ESCALA, modo));
    }

    public Money mas(Money otro) {
        return new Money(valor.add(otro.valor));
    }

    public Money menos(Money otro) {
        return new Money(valor.subtract(otro.valor));
    }

    public Money negado() {
        return new Money(valor.negate());
    }

    /** El importe por un factor (una tasa, una cantidad), redondeado con el modo explícito. */
    public Money por(BigDecimal factor, RoundingMode modo) {
        return redondeado(valor.multiply(factor), modo);
    }

    public boolean esCero() {
        return valor.signum() == 0;
    }

    public boolean esNegativo() {
        return valor.signum() < 0;
    }

    @Override
    public int compareTo(Money otro) {
        return valor.compareTo(otro.valor);
    }

    /** El importe como texto, sin notación científica: así va en el JSON (ENGINEERING_PRINCIPLES §3). */
    @Override
    public String toString() {
        return valor.toPlainString();
    }
}
