package com.veris.conciliacion.core.matching;

import com.veris.conciliacion.core.matching.ResultadoDeCruce.Colision;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.Conciliado;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.DiferenciaDeValor;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.Propuesto;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.SinRegistro;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * El cruce de los vales de una corrida contra las cuentas por cobrar de todos los bancos (RB-17), por los niveles del
 * liquidador y en su orden (DOC-013 §3.2.3; AP-261). La marca no es llave (RB-18).
 *
 * <p>En cada nivel, un vale se resuelve mirando a la vez todos los vales y todas las cuentas por cobrar con su misma
 * llave, así que el resultado no depende del orden de los registros (CA-021-02) y ninguna cuenta por cobrar se asigna a
 * dos vales (RB-33). Solo baja al nivel siguiente el vale que no encontró ninguna candidata. El que encontró alguna
 * queda resuelto en ese nivel: cruzado, en colisión o con diferencia de valor. Sus candidatas quedan reservadas y un
 * nivel más débil no se las ofrece a otro vale: el motor nunca elige entre candidatas (RB-27).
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
            Map<LlaveDeCruce, List<PartidaCandidata>> partidasPorLlave = partidasPorLlave(libres, nivel);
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
                    resultados.add(resolver(vale, nivel, candidatas, valesDeLaPartida));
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
            List<PartidaCandidata> libres, NivelDeCruce nivel) {
        Map<LlaveDeCruce, List<PartidaCandidata>> partidasPorLlave = new HashMap<>();
        for (PartidaCandidata partida : libres) {
            LlaveDeCruce llave = LlaveDeCruce.de(partida.llaves(), nivel);
            if (llave.completa()) {
                partidasPorLlave
                        .computeIfAbsent(llave, sinPartidas -> new ArrayList<>())
                        .add(partida);
            }
        }
        return partidasPorLlave;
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
     * reporte o si alguna es también candidata de otro vale.
     */
    private static ResultadoDeCruce resolver(
            VoucherACruzar vale,
            NivelDeCruce nivel,
            List<PartidaCandidata> candidatas,
            Map<Long, Integer> valesDeLaPartida) {
        PartidaCandidata partida = candidatas.getFirst();
        boolean disputada = candidatas.stream().anyMatch(candidata -> valesDeLaPartida.get(candidata.id()) > 1);
        if (candidatas.size() > 1 || disputada || !partida.identidadUnica()) {
            return new Colision(vale.id(), candidatas, nivel.id());
        }
        if (partida.valor().compareTo(vale.valor()) != 0) {
            return new DiferenciaDeValor(vale.id(), partida, vale.valor().menos(partida.valor()), nivel.id());
        }
        return nivel.requiereConfirmacion()
                ? new Propuesto(vale.id(), partida, nivel.id())
                : new Conciliado(vale.id(), partida, nivel.id());
    }
}
