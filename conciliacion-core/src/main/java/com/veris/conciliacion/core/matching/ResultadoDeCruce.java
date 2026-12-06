package com.veris.conciliacion.core.matching;

import com.veris.conciliacion.core.canonical.Money;
import java.util.List;

/** Lo que sale del cruce para un vale. Todo vale termina en uno de estos resultados (CA-019-03). */
public sealed interface ResultadoDeCruce
        permits ResultadoDeCruce.Conciliado,
                ResultadoDeCruce.Propuesto,
                ResultadoDeCruce.DiferenciaDeValor,
                ResultadoDeCruce.Colision,
                ResultadoDeCruce.SinRegistro {

    long voucherId();

    /**
     * Una sola cuenta por cobrar con sus llaves y su mismo valor, que no es candidata de ningún otro vale, en un nivel
     * que concilia solo.
     *
     * @param nivel el nivel con que se obtuvo (CA-019-02)
     */
    record Conciliado(long voucherId, PartidaCandidata partida, String nivel) implements ResultadoDeCruce {}

    /**
     * Lo mismo, en un nivel que pide la confirmación de una persona: el cruce se propone y el vale no queda conciliado
     * hasta que alguien lo confirme (RB-26; CA-019-02).
     *
     * @param nivel el nivel con que se obtuvo
     */
    record Propuesto(long voucherId, PartidaCandidata partida, String nivel) implements ResultadoDeCruce {}

    /**
     * Una sola cuenta por cobrar con sus llaves, pero con otro valor (AP-191, decisión 4).
     *
     * @param diferencia el valor del vale menos el de la cuenta por cobrar (liquidador − ERP), con el mismo signo que la
     *     bandeja de errores
     * @param nivel el nivel en que se encontró
     */
    record DiferenciaDeValor(long voucherId, PartidaCandidata partida, Money diferencia, String nivel)
            implements ResultadoDeCruce {}

    /**
     * Varias cuentas por cobrar con sus llaves, una que se repite en el reporte o una que también es candidata de otro
     * vale: no se concilia y se reporta (RB-27, RB-33).
     *
     * @param candidatos las cuentas por cobrar con sus llaves, en orden de id
     * @param nivel el nivel en que se encontraron
     */
    record Colision(long voucherId, List<PartidaCandidata> candidatos, String nivel) implements ResultadoDeCruce {
        public Colision {
            candidatos = List.copyOf(candidatos);
        }
    }

    /** Ninguna cuenta por cobrar con sus llaves, en ningún nivel. */
    record SinRegistro(long voucherId) implements ResultadoDeCruce {}
}
