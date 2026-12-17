package com.veris.conciliacion.core.matching;

import com.veris.conciliacion.core.canonical.Money;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Explica los vales que quedaron sin conciliar comparándolos con las cuentas por cobrar que también quedaron sin
 * conciliar (AP-401). Las busca por lote y vale y, solo para el vale mal digitado, por lote, valor y fecha, sin recorrer
 * todas para cada vale. Los importes se comparan exactos.
 */
public final class ClasificadorDeRechazos {

    /**
     * Un vale sin conciliar.
     *
     * @param fueraDelCruce su causa si no entró en el cruce: no se compara, pero se le relacionan las cuentas por cobrar
     *     de su lote y vale
     */
    public record ValeSinConciliar(
            long id,
            String lote,
            String voucher,
            Money valor,
            LocalDate fecha,
            Optional<CausaDeRechazo> fueraDelCruce) {

        public ValeSinConciliar {
            Objects.requireNonNull(valor, "valor");
            Objects.requireNonNull(fueraDelCruce, "fueraDelCruce");
        }
    }

    /** Una cuenta por cobrar sin conciliar. */
    public record CuentaSinConciliar(long id, String lote, String voucher, Money valor, LocalDate fecha) {

        public CuentaSinConciliar {
            Objects.requireNonNull(valor, "valor");
        }
    }

    /**
     * Un vale con su causa.
     *
     * @param relacionadas las cuentas por cobrar que explican la causa, en el orden en que llegaron
     * @param igualesEnElBanco cuántos vales sin conciliar tienen su mismo lote, vale, valor y fecha, contándolo
     * @param hayUnaIgual si hay una sola cuenta por cobrar con su lote, vale, valor y fecha que no quedó cruzada
     */
    public record Clasificado(
            ValeSinConciliar vale,
            CausaDeRechazo causa,
            List<CuentaSinConciliar> relacionadas,
            int igualesEnElBanco,
            boolean hayUnaIgual) {

        public Clasificado {
            relacionadas = List.copyOf(relacionadas);
        }

        public Money valorRelacionado() {
            return suma(relacionadas);
        }
    }

    private record LoteYVale(String lote, String voucher) {}

    private record Registro(String lote, String voucher, Money valor, LocalDate fecha) {}

    private record LoteValorYFecha(String lote, Money valor, LocalDate fecha) {}

    private final Map<LoteYVale, List<CuentaSinConciliar>> porVale = new HashMap<>();
    private final Map<LoteValorYFecha, List<CuentaSinConciliar>> porValorYFecha = new HashMap<>();
    private final Map<Registro, Integer> enElBanco = new HashMap<>();

    private ClasificadorDeRechazos(List<ValeSinConciliar> vales, List<CuentaSinConciliar> cuentas) {
        for (CuentaSinConciliar cuenta : cuentas) {
            if (cuenta.lote() == null || cuenta.voucher() == null) {
                continue;
            }
            porVale.computeIfAbsent(new LoteYVale(cuenta.lote(), cuenta.voucher()), llave -> new ArrayList<>())
                    .add(cuenta);
            porValorYFecha
                    .computeIfAbsent(
                            new LoteValorYFecha(cuenta.lote(), cuenta.valor(), cuenta.fecha()),
                            llave -> new ArrayList<>())
                    .add(cuenta);
        }
        for (ValeSinConciliar vale : vales) {
            if (comparable(vale) && vale.fueraDelCruce().isEmpty()) {
                enElBanco.merge(registro(vale), 1, Integer::sum);
            }
        }
    }

    /** Cada vale con su causa, en el mismo orden. */
    public static List<Clasificado> clasificar(List<ValeSinConciliar> vales, List<CuentaSinConciliar> cuentas) {
        ClasificadorDeRechazos clasificador = new ClasificadorDeRechazos(vales, cuentas);
        return vales.stream().map(clasificador::clasificar).toList();
    }

    private Clasificado clasificar(ValeSinConciliar vale) {
        List<CuentaSinConciliar> delVale = comparable(vale)
                ? porVale.getOrDefault(new LoteYVale(vale.lote(), vale.voucher()), List.of())
                : List.of();
        if (vale.fueraDelCruce().isPresent()) {
            return new Clasificado(vale, vale.fueraDelCruce().get(), delVale, 1, false);
        }
        int enElBancoIguales = comparable(vale) ? enElBanco.get(registro(vale)) : 1;
        List<CuentaSinConciliar> delValor = delVale.stream()
                .filter(cuenta -> cuenta.valor().equals(vale.valor()))
                .toList();
        List<CuentaSinConciliar> iguales = delValor.stream()
                .filter(cuenta -> Objects.equals(cuenta.fecha(), vale.fecha()))
                .toList();
        boolean unaIgual = iguales.size() == 1;
        if (iguales.size() > 1 || enElBancoIguales > 1) {
            List<CuentaSinConciliar> relacionadas = iguales.isEmpty() ? delVale : iguales;
            return new Clasificado(vale, CausaDeRechazo.AMBIGUO, relacionadas, enElBancoIguales, unaIgual);
        }
        if (unaIgual) {
            // El cruce la vio y no la concilió: una persona rechazó la propuesta. Ninguna regla la describe
            return new Clasificado(vale, CausaDeRechazo.SIN_REGISTRO_AX, iguales, enElBancoIguales, true);
        }
        if (!delValor.isEmpty()) {
            return new Clasificado(vale, CausaDeRechazo.SOLO_FECHA, delValor, enElBancoIguales, false);
        }
        if (delVale.size() > 1 && suma(delVale).equals(vale.valor())) {
            return new Clasificado(vale, CausaDeRechazo.COBRO_DIVIDIDO, delVale, enElBancoIguales, false);
        }
        if (!delVale.isEmpty()) {
            return new Clasificado(vale, CausaDeRechazo.VALOR_DISTINTO, delVale, enElBancoIguales, false);
        }
        List<CuentaSinConciliar> deOtroVale = comparable(vale)
                ? porValorYFecha.getOrDefault(new LoteValorYFecha(vale.lote(), vale.valor(), vale.fecha()), List.of())
                : List.of();
        CausaDeRechazo causa = deOtroVale.isEmpty() ? CausaDeRechazo.SIN_REGISTRO_AX : CausaDeRechazo.VALE_DISTINTO;
        return new Clasificado(vale, causa, deOtroVale, enElBancoIguales, false);
    }

    private static Money suma(List<CuentaSinConciliar> cuentas) {
        return cuentas.stream().map(CuentaSinConciliar::valor).reduce(Money.CERO, Money::mas);
    }

    /** Sin lote o sin vale no hay con qué buscarlo. */
    private static boolean comparable(ValeSinConciliar vale) {
        return vale.lote() != null && vale.voucher() != null;
    }

    private static Registro registro(ValeSinConciliar vale) {
        return new Registro(vale.lote(), vale.voucher(), vale.valor(), vale.fecha());
    }
}
