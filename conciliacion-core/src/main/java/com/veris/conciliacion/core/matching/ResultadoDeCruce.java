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
     * Una cuenta por cobrar que una persona tiene que confirmar: el vale no queda conciliado hasta entonces (RB-26). Se
     * propone en dos casos: un nivel que pide confirmación encontró una sola, con sus llaves y su valor (CA-019-02); o un
     * nivel encontró varias y solo una tiene el importe del vale (AP-266).
     *
     * @param nivel el nivel con que se obtuvo
     * @param conOtroImporte en el segundo caso, las otras candidatas, en orden de id; vacía en el primero
     */
    record Propuesto(long voucherId, PartidaCandidata partida, String nivel, List<PartidaCandidata> conOtroImporte)
            implements ResultadoDeCruce {

        public Propuesto {
            conOtroImporte = List.copyOf(conOtroImporte);
        }

        /** La propuesta de un nivel que pide confirmación. */
        public Propuesto(long voucherId, PartidaCandidata partida, String nivel) {
            this(voucherId, partida, nivel, List.of());
        }

        /** Si se propone para resolver una colisión: solo esta candidata tiene el importe del vale (AP-266). */
        public boolean porImporte() {
            return !conOtroImporte.isEmpty();
        }
    }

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
     * @param causa por qué, para decírselo a la analista (AP-271)
     * @param llaves las llaves del nivel, para nombrarlas en el mensaje
     * @param conSuImporte cuántas candidatas tienen el importe del vale
     */
    record Colision(
            long voucherId,
            List<PartidaCandidata> candidatos,
            String nivel,
            CausaDeColision causa,
            List<String> llaves,
            int conSuImporte)
            implements ResultadoDeCruce {
        public Colision {
            candidatos = List.copyOf(candidatos);
            llaves = List.copyOf(llaves);
        }
    }

    /** Ninguna cuenta por cobrar con sus llaves, en ningún nivel. */
    record SinRegistro(long voucherId) implements ResultadoDeCruce {}
}
