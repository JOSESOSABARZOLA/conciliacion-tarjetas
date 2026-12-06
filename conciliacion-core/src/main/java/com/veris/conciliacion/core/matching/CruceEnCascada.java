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
import java.util.Optional;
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
     * @return un resultado por vale, en orden de id del vale
     */
    public static List<ResultadoDeCruce> cruzar(
            List<VoucherACruzar> vales, List<PartidaCandidata> universo, List<NivelDeCruce> niveles) {
        if (niveles.isEmpty()) {
            throw new IllegalArgumentException("El cruce necesita al menos un nivel");
        }
        List<ResultadoDeCruce> resultados = new ArrayList<>();
        List<VoucherACruzar> pendientes = vales;
        List<PartidaCandidata> libres = universo;
        for (NivelDeCruce nivel : niveles) {
            Set<Long> reservadas = new HashSet<>();
            List<VoucherACruzar> sinCandidatas = new ArrayList<>();
            Map<LlaveDeCruce, List<PartidaCandidata>> partidasPorLlave = partidasPorLlave(libres, nivel);
            Map<LlaveDeCruce, Integer> valesPorLlave = new HashMap<>();
            pendientes.forEach(vale -> valesPorLlave.merge(LlaveDeCruce.de(vale.llaves(), nivel), 1, Integer::sum));
            for (VoucherACruzar vale : pendientes) {
                Optional<EnElNivel> resuelto = resolver(vale, nivel, partidasPorLlave, valesPorLlave);
                if (resuelto.isEmpty()) {
                    sinCandidatas.add(vale);
                } else {
                    resultados.add(resuelto.get().resultado());
                    resuelto.get().candidatas().forEach(partida -> reservadas.add(partida.id()));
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

    /** Un vale resuelto en un nivel, con las cuentas por cobrar que quedan reservadas por él. */
    private record EnElNivel(ResultadoDeCruce resultado, List<PartidaCandidata> candidatas) {}

    /** El resultado de un vale en un nivel; vacío si no tiene ninguna candidata y debe buscarse en el siguiente. */
    private static Optional<EnElNivel> resolver(
            VoucherACruzar vale,
            NivelDeCruce nivel,
            Map<LlaveDeCruce, List<PartidaCandidata>> partidasPorLlave,
            Map<LlaveDeCruce, Integer> valesPorLlave) {
        LlaveDeCruce llave = LlaveDeCruce.de(vale.llaves(), nivel);
        List<PartidaCandidata> candidatas =
                llave.completa() ? partidasPorLlave.getOrDefault(llave, List.of()) : List.of();
        if (candidatas.isEmpty()) {
            return Optional.empty();
        }
        PartidaCandidata partida = candidatas.getFirst();
        if (candidatas.size() > 1 || valesPorLlave.get(llave) > 1 || !partida.identidadUnica()) {
            List<PartidaCandidata> enOrden = candidatas.stream()
                    .sorted(Comparator.comparingLong(PartidaCandidata::id))
                    .toList();
            return Optional.of(new EnElNivel(new Colision(vale.id(), enOrden, nivel.id()), enOrden));
        }
        ResultadoDeCruce resultado;
        if (partida.valor().compareTo(vale.valor()) != 0) {
            resultado = new DiferenciaDeValor(vale.id(), partida, vale.valor().menos(partida.valor()), nivel.id());
        } else if (nivel.requiereConfirmacion()) {
            resultado = new Propuesto(vale.id(), partida, nivel.id());
        } else {
            resultado = new Conciliado(vale.id(), partida, nivel.id());
        }
        return Optional.of(new EnElNivel(resultado, candidatas));
    }
}
