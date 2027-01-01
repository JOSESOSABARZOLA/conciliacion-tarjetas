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
     * propone en cuatro casos: un nivel que pide confirmación encontró una sola, con sus llaves y su valor (CA-019-02); un
     * nivel encontró varias y solo una tiene el importe del vale (AP-266); un nivel que concilia solo encontró una sola,
     * pero con la fecha fuera de su margen (AP-402); o la encontró, pero otra cuenta por cobrar comparte con el vale los
     * campos por los que el nivel exige que sea única, o falta un dato que el nivel exige (AP-542).
     *
     * @param nivel el nivel con que se obtuvo
     * @param conOtroImporte en el segundo caso, las otras candidatas, en orden de id; vacía en los demás
     * @param fueraDelMargen si es el tercer caso
     * @param conDuda si es el cuarto caso
     */
    record Propuesto(
            long voucherId,
            PartidaCandidata partida,
            String nivel,
            List<PartidaCandidata> conOtroImporte,
            boolean fueraDelMargen,
            boolean conDuda)
            implements ResultadoDeCruce {

        public Propuesto {
            conOtroImporte = List.copyOf(conOtroImporte);
        }

        /** La propuesta de un nivel que pide confirmación. */
        public Propuesto(long voucherId, PartidaCandidata partida, String nivel) {
            this(voucherId, partida, nivel, List.of(), false, false);
        }

        /** La propuesta de la única candidata con el importe del vale (AP-266). */
        public Propuesto(
                long voucherId, PartidaCandidata partida, String nivel, List<PartidaCandidata> conOtroImporte) {
            this(voucherId, partida, nivel, conOtroImporte, false, false);
        }

        /** La propuesta de una cuenta por cobrar con la fecha fuera del margen del nivel (AP-402). */
        public static Propuesto porFecha(long voucherId, PartidaCandidata partida, String nivel) {
            return new Propuesto(voucherId, partida, nivel, List.of(), true, false);
        }

        /** La propuesta de una cuenta por cobrar que no es la única parecida al vale, o a la que le falta un dato (AP-542). */
        public static Propuesto porDuda(long voucherId, PartidaCandidata partida, String nivel) {
            return new Propuesto(voucherId, partida, nivel, List.of(), false, true);
        }

        /** Si se propone para resolver una colisión: solo esta candidata tiene el importe del vale (AP-266). */
        public boolean porImporte() {
            return !conOtroImporte.isEmpty();
        }

        /** Si se propone aunque su nivel concilie solo: por el importe (AP-266), la fecha (AP-402) o una duda (AP-542). */
        public boolean porExcepcion() {
            return porImporte() || fueraDelMargen || conDuda;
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
