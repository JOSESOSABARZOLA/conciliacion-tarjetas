package com.veris.conciliacion.core.matching;

import com.veris.conciliacion.core.canonical.Money;
import java.util.List;

/** Lo que sale del cruce exacto para un vale. Todo vale termina en uno de estos resultados (CA-019-03). */
public sealed interface ResultadoDeCruce
        permits ResultadoDeCruce.Conciliado,
                ResultadoDeCruce.DiferenciaDeValor,
                ResultadoDeCruce.Colision,
                ResultadoDeCruce.SinRegistro {

    long voucherId();

    /** Una sola cuenta por cobrar con sus llaves y su mismo valor, que no es candidata de ningún otro vale. */
    record Conciliado(long voucherId, PartidaCandidata partida) implements ResultadoDeCruce {}

    /**
     * Una sola cuenta por cobrar con sus llaves, pero con otro valor (AP-191, decisión 4).
     *
     * @param diferencia el valor del vale menos el de la cuenta por cobrar (liquidador − ERP), con el mismo signo que la
     *     bandeja de errores
     */
    record DiferenciaDeValor(long voucherId, PartidaCandidata partida, Money diferencia) implements ResultadoDeCruce {}

    /**
     * Varias cuentas por cobrar con sus llaves, o una que también es candidata de otro vale: no se concilia y se
     * reporta (RB-27, RB-33).
     *
     * @param candidatos las cuentas por cobrar con sus llaves, en orden de id
     */
    record Colision(long voucherId, List<PartidaCandidata> candidatos) implements ResultadoDeCruce {

        public Colision {
            candidatos = List.copyOf(candidatos);
        }
    }

    /** Ninguna cuenta por cobrar con sus llaves. */
    record SinRegistro(long voucherId) implements ResultadoDeCruce {}
}
