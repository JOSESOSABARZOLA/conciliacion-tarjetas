package com.veris.conciliacion.core.matching;

import com.veris.conciliacion.core.canonical.Money;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.Colision;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.Conciliado;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.DiferenciaDeValor;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.Propuesto;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.SinRegistro;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * El cruce de los vales de una corrida contra las cuentas por cobrar de todos los bancos (RB-17), por los niveles del
 * liquidador y en su orden (DOC-013 §3.2.3; AP-261). La marca no es llave (RB-18).
 *
 * <p>En cada nivel, un vale se resuelve mirando a la vez todos los vales y todas las cuentas por cobrar con su misma
 * llave, así que el resultado no depende del orden de los registros (CA-021-02) y ninguna cuenta por cobrar se asigna a
 * dos vales (RB-33). Solo baja al nivel siguiente el vale que no encontró ninguna candidata. El que encontró alguna
 * queda resuelto en ese nivel: cruzado, propuesto, en colisión o con diferencia de valor. Sus candidatas quedan
 * reservadas y un nivel más débil no se las ofrece a otro vale.
 *
 * <p>El motor nunca elige solo entre candidatas (RB-27). Si un vale tiene varias y solo una tiene su importe, se la
 * propone a una persona, con las otras a la vista (AP-266).
 *
 * <p>Un nivel con margen de fecha solo concilia si la fecha del vale y la de la cuenta por cobrar no se separan más que
 * ese margen. Fuera de él, o sin una de las dos fechas, la propone: coinciden sus llaves y su valor, así que tampoco es
 * un error (AP-402).
 *
 * <p>Un nivel que exige una sola cuenta por cobrar con unos campos tampoco concilia si otra los comparte, ni si falta un
 * dato que exige: la propone (AP-542).
 */
public final class CruceEnCascada {

    private CruceEnCascada() {}

    /**
     * @param niveles los niveles del liquidador, en el orden de su pack; al menos uno
     * @param rechazadas por vale, las identidades de las cuentas por cobrar con las que una persona rechazó cruzarlo:
     *     ese par no se vuelve a ofrecer en ningún nivel (AP-264)
     * @return un resultado por vale, en orden de id del vale
     */
    public static List<ResultadoDeCruce> cruzar(
            List<VoucherACruzar> vales,
            List<PartidaCandidata> universo,
            List<NivelDeCruce> niveles,
            Map<Long, Set<String>> rechazadas) {
        if (niveles.isEmpty()) {
            throw new IllegalArgumentException("El cruce necesita al menos un nivel");
        }
        List<ResultadoDeCruce> resultados = new ArrayList<>();
        List<VoucherACruzar> pendientes = vales;
        List<PartidaCandidata> libres = universo;
        for (NivelDeCruce nivel : niveles) {
            Map<LlaveDeCruce, List<PartidaCandidata>> partidasPorLlave = partidasPorLlave(libres, nivel.llaves());
            Map<LlaveDeCruce, List<PartidaCandidata>> partidasParecidas =
                    nivel.unicaPor().isEmpty() ? Map.of() : partidasPorLlave(libres, nivel.unicaPor());
            Map<Long, List<PartidaCandidata>> candidatasDelVale = new HashMap<>();
            Map<Long, Integer> valesDeLaPartida = new HashMap<>();
            for (VoucherACruzar vale : pendientes) {
                List<PartidaCandidata> candidatas = candidatas(vale, nivel, partidasPorLlave, rechazadas);
                candidatasDelVale.put(vale.id(), candidatas);
                candidatas.forEach(partida -> valesDeLaPartida.merge(partida.id(), 1, Integer::sum));
            }
            Set<Long> reservadas = new HashSet<>();
            List<VoucherACruzar> sinCandidatas = new ArrayList<>();
            for (VoucherACruzar vale : pendientes) {
                List<PartidaCandidata> candidatas = candidatasDelVale.get(vale.id());
                if (candidatas.isEmpty()) {
                    sinCandidatas.add(vale);
                } else {
                    ResultadoDeCruce resultado = resolver(vale, nivel, candidatas, valesDeLaPartida);
                    resultados.add(
                            resultado instanceof Conciliado conciliado
                                            && hayDuda(vale, conciliado.partida(), nivel, partidasParecidas, rechazadas)
                                    ? Propuesto.porDuda(vale.id(), conciliado.partida(), nivel.id())
                                    : resultado);
                    candidatas.forEach(partida -> reservadas.add(partida.id()));
                }
            }
            pendientes = sinCandidatas;
            libres = libres.stream()
                    .filter(partida -> !reservadas.contains(partida.id()))
                    .toList();
        }
        pendientes.forEach(vale -> resultados.add(new SinRegistro(vale.id())));
        resultados.sort(Comparator.comparingLong(ResultadoDeCruce::voucherId));
        return List.copyOf(resultados);
    }

    private static Map<LlaveDeCruce, List<PartidaCandidata>> partidasPorLlave(
            List<PartidaCandidata> libres, List<String> campos) {
        Map<LlaveDeCruce, List<PartidaCandidata>> partidasPorLlave = new HashMap<>();
        for (PartidaCandidata partida : libres) {
            LlaveDeCruce llave = LlaveDeCruce.de(partida.llaves(), campos);
            if (llave.completa()) {
                partidasPorLlave
                        .computeIfAbsent(llave, sinPartidas -> new ArrayList<>())
                        .add(partida);
            }
        }
        return partidasPorLlave;
    }

    /** Si falta en el vale o en la cuenta por cobrar un dato que el nivel exige, o si otra se le parece (AP-542). */
    private static boolean hayDuda(
            VoucherACruzar vale,
            PartidaCandidata suya,
            NivelDeCruce nivel,
            Map<LlaveDeCruce, List<PartidaCandidata>> partidasParecidas,
            Map<Long, Set<String>> rechazadas) {
        return !LlaveDeCruce.de(vale.llaves(), nivel.conDato()).completa()
                || !LlaveDeCruce.de(suya.llaves(), nivel.conDato()).completa()
                || hayOtraParecida(vale, suya, nivel, partidasParecidas, rechazadas);
    }

    /**
     * Si otra cuenta por cobrar libre comparte con el vale los campos por los que el nivel exige que sea única, sin contar
     * las que una persona le rechazó: entonces no se sabe cuál es la suya y decide una persona (AP-542; RB-27).
     */
    private static boolean hayOtraParecida(
            VoucherACruzar vale,
            PartidaCandidata suya,
            NivelDeCruce nivel,
            Map<LlaveDeCruce, List<PartidaCandidata>> partidasParecidas,
            Map<Long, Set<String>> rechazadas) {
        if (nivel.unicaPor().isEmpty()) {
            return false;
        }
        Set<String> descartadas = rechazadas.getOrDefault(vale.id(), Set.of());
        return partidasParecidas.getOrDefault(LlaveDeCruce.de(vale.llaves(), nivel.unicaPor()), List.of()).stream()
                .anyMatch(partida -> partida.id() != suya.id() && !descartadas.contains(partida.identidadHash()));
    }

    /** Las cuentas por cobrar libres con la llave del vale en el nivel, en orden de id y sin las que se le rechazaron. */
    private static List<PartidaCandidata> candidatas(
            VoucherACruzar vale,
            NivelDeCruce nivel,
            Map<LlaveDeCruce, List<PartidaCandidata>> partidasPorLlave,
            Map<Long, Set<String>> rechazadas) {
        LlaveDeCruce llave = LlaveDeCruce.de(vale.llaves(), nivel);
        if (!llave.completa()) {
            return List.of();
        }
        Set<String> suyas = rechazadas.getOrDefault(vale.id(), Set.of());
        return partidasPorLlave.getOrDefault(llave, List.of()).stream()
                .filter(partida -> !suyas.contains(partida.identidadHash()))
                .sorted(Comparator.comparingLong(PartidaCandidata::id))
                .toList();
    }

    /**
     * El resultado de un vale con candidatas en un nivel. Es una colisión si tiene varias, si alguna se repite en el
     * reporte o si alguna es también candidata de otro vale; salvo que tenga varias, ninguna de otro vale, y solo una
     * con su importe: esa se propone (AP-266).
     */
    private static ResultadoDeCruce resolver(
            VoucherACruzar vale,
            NivelDeCruce nivel,
            List<PartidaCandidata> candidatas,
            Map<Long, Integer> valesDeLaPartida) {
        PartidaCandidata partida = candidatas.getFirst();
        boolean disputada = candidatas.stream().anyMatch(candidata -> valesDeLaPartida.get(candidata.id()) > 1);
        if (candidatas.size() > 1 && !disputada) {
            Optional<Propuesto> porImporte = porImporte(vale, nivel, candidatas);
            if (porImporte.isPresent()) {
                return porImporte.get();
            }
        }
        if (candidatas.size() > 1 || disputada || !partida.identidadUnica()) {
            int conSuImporte = (int) candidatas.stream()
                    .filter(candidata -> candidata.valor().compareTo(vale.valor()) == 0)
                    .count();
            CausaDeColision causa = causa(candidatas, disputada);
            if (causa == CausaDeColision.VARIAS_CANDIDATAS
                    && nivel.variasLineas()
                    && conSuImporte == 0
                    && sumanElImporte(vale, candidatas)) {
                causa = CausaDeColision.SUMAN_EL_IMPORTE;
            }
            return new Colision(vale.id(), candidatas, nivel.id(), causa, nivel.llaves(), conSuImporte);
        }
        if (partida.valor().compareTo(vale.valor()) != 0) {
            return new DiferenciaDeValor(vale.id(), partida, vale.valor().menos(partida.valor()), nivel.id());
        }
        if (nivel.requiereConfirmacion()) {
            return new Propuesto(vale.id(), partida, nivel.id());
        }
        return dentroDelMargen(vale, partida, nivel)
                ? new Conciliado(vale.id(), partida, nivel.id())
                : Propuesto.porFecha(vale.id(), partida, nivel.id());
    }

    /** Si el nivel no mira la fecha, o las dos fechas se separan como mucho su margen, antes o después (AP-402). */
    private static boolean dentroDelMargen(VoucherACruzar vale, PartidaCandidata partida, NivelDeCruce nivel) {
        if (nivel.margenDeFecha().isEmpty()) {
            return true;
        }
        String delVale = vale.llaves().get(NivelDeCruce.FECHA_DEL_VALE);
        String deLaPartida = partida.llaves().get(NivelDeCruce.FECHA_DEL_VALE);
        if (delVale == null || deLaPartida == null) {
            return false;
        }
        long dias = ChronoUnit.DAYS.between(LocalDate.parse(delVale), LocalDate.parse(deLaPartida));
        return Math.abs(dias) <= nivel.margenDeFecha().getAsInt();
    }

    /**
     * Si todas las candidatas juntas suman el importe del vale al centavo (AP-364, P3). Todas, nunca una parte: elegir
     * qué líneas sumar sería elegir entre ellas (RB-27).
     */
    private static boolean sumanElImporte(VoucherACruzar vale, List<PartidaCandidata> candidatas) {
        Money suma = candidatas.stream().map(PartidaCandidata::valor).reduce(Money.CERO, Money::mas);
        return suma.compareTo(vale.valor()) == 0;
    }

    /** Por qué no se concilia (AP-271): la disputa con otro vale primero, luego la línea repetida en el reporte. */
    private static CausaDeColision causa(List<PartidaCandidata> candidatas, boolean disputada) {
        if (disputada) {
            return CausaDeColision.COMPARTIDA_CON_OTRO_VALE;
        }
        return candidatas.stream().anyMatch(candidata -> !candidata.identidadUnica())
                ? CausaDeColision.REPETIDA_EN_EL_REPORTE
                : CausaDeColision.VARIAS_CANDIDATAS;
    }

    /**
     * AP-266: de las candidatas de un vale, la única con su importe, si no se repite en el reporte. Se propone aunque el
     * nivel concilie solo: decide una persona, que ve también las otras.
     */
    private static Optional<Propuesto> porImporte(
            VoucherACruzar vale, NivelDeCruce nivel, List<PartidaCandidata> candidatas) {
        List<PartidaCandidata> conSuImporte = candidatas.stream()
                .filter(candidata -> candidata.valor().compareTo(vale.valor()) == 0)
                .toList();
        if (conSuImporte.size() != 1 || !conSuImporte.getFirst().identidadUnica()) {
            return Optional.empty();
        }
        PartidaCandidata suya = conSuImporte.getFirst();
        List<PartidaCandidata> otras = candidatas.stream()
                .filter(candidata -> candidata.id() != suya.id())
                .toList();
        return Optional.of(new Propuesto(vale.id(), suya, nivel.id(), otras));
    }
}
