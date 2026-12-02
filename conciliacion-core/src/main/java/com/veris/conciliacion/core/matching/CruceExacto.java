package com.veris.conciliacion.core.matching;

import com.veris.conciliacion.core.matching.ResultadoDeCruce.Colision;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.Conciliado;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.DiferenciaDeValor;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.SinRegistro;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * El cruce exacto de los vales de una corrida contra las cuentas por cobrar de todos los bancos (RB-17), por las
 * llaves del nivel exacto del liquidador (AP-186). La marca no es llave (RB-18).
 *
 * <p>Cada vale se resuelve mirando a la vez todos los vales y todas las cuentas por cobrar con su misma llave, así que
 * el resultado no depende del orden de los registros (CA-021-02) y ninguna cuenta por cobrar se asigna a dos vales
 * (RB-33): si una llave tiene más de una cuenta por cobrar, o más de un vale, todos esos vales quedan en colisión
 * (RB-27).
 */
public final class CruceExacto {

    private CruceExacto() {}

    /** @return un resultado por vale, en orden de id del vale */
    public static List<ResultadoDeCruce> cruzar(List<VoucherACruzar> vales, List<PartidaCandidata> universo) {
        Map<LlaveDeCruce, List<PartidaCandidata>> partidasPorLlave = new HashMap<>();
        for (PartidaCandidata partida : universo) {
            if (partida.llave().completa()) {
                partidasPorLlave
                        .computeIfAbsent(partida.llave(), llave -> new ArrayList<>())
                        .add(partida);
            }
        }
        Map<LlaveDeCruce, Integer> valesPorLlave = new HashMap<>();
        vales.forEach(vale -> valesPorLlave.merge(vale.llave(), 1, Integer::sum));

        return vales.stream()
                .sorted(Comparator.comparingLong(VoucherACruzar::id))
                .map(vale -> resolver(vale, partidasPorLlave, valesPorLlave))
                .toList();
    }

    private static ResultadoDeCruce resolver(
            VoucherACruzar vale,
            Map<LlaveDeCruce, List<PartidaCandidata>> partidasPorLlave,
            Map<LlaveDeCruce, Integer> valesPorLlave) {
        List<PartidaCandidata> candidatos =
                vale.llave().completa() ? partidasPorLlave.getOrDefault(vale.llave(), List.of()) : List.of();
        if (candidatos.isEmpty()) {
            return new SinRegistro(vale.id());
        }
        if (candidatos.size() > 1 || valesPorLlave.get(vale.llave()) > 1) {
            return new Colision(
                    vale.id(),
                    candidatos.stream()
                            .sorted(Comparator.comparingLong(PartidaCandidata::id))
                            .toList());
        }
        PartidaCandidata partida = candidatos.getFirst();
        if (partida.valor().compareTo(vale.valor()) == 0) {
            return new Conciliado(vale.id(), partida);
        }
        return new DiferenciaDeValor(vale.id(), partida, vale.valor().menos(partida.valor()));
    }
}
