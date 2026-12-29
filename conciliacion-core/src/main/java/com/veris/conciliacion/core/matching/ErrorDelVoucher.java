package com.veris.conciliacion.core.matching;

import com.veris.conciliacion.core.calculation.CausalExplicada;
import com.veris.conciliacion.core.calculation.CausalExplicada.EnElCatalogo;
import com.veris.conciliacion.core.calculation.CausalExplicada.FueraDelCatalogo;
import com.veris.conciliacion.core.calculation.CausalExplicada.SinCatalogo;
import com.veris.conciliacion.core.calculation.CausalExplicada.SinDescripcion;
import com.veris.conciliacion.core.canonical.Money;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.Colision;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.Conciliado;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.DiferenciaDeValor;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.Propuesto;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.SinRegistro;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Lo no cruzado de un vale, con su motivo del catálogo (HU-036; CA-036-01). El detalle no lleva datos del registro:
 * solo cifras y cuántos candidatos hubo.
 *
 * @param voucherId el vale
 * @param motivo el motivo, un código de {@code motivos_error}
 * @param detalle por qué, en una frase
 * @param candidatos las cuentas por cobrar candidatas, si las hubo
 */
public record ErrorDelVoucher(long voucherId, MotivoDeError motivo, String detalle, List<PartidaCandidata> candidatos) {

    private static final String RECHAZADO = "Rechazado por el liquidador";
    private static final String FUERA_DEL_CRUCE = ": no entra en el cruce";

    /** Cómo se nombra cada llave del cruce en un mensaje para la analista (AP-271). */
    private static final Map<String, String> NOMBRES_DE_LLAVES = Map.of(
            "lote", "lote",
            "voucher", "número de vale",
            "autorizacion", "autorización",
            "referencia", "referencia",
            "valor_total", "valor",
            "fecha_vale", "fecha");

    public ErrorDelVoucher {
        candidatos = List.copyOf(candidatos);
    }

    /**
     * El vale cuyas cifras no cumplen las fórmulas de su pack (DIN-14; AP-293, D-P2 a). El detalle nombra las fórmulas,
     * no las cifras.
     *
     * @param formulas los identificadores de las fórmulas del pack que no cumple, al menos una
     */
    public static ErrorDelVoucher formulaIncumplida(long voucherId, List<String> formulas) {
        if (formulas.isEmpty()) {
            throw new IllegalArgumentException("Un vale que no cumple las fórmulas incumple al menos una");
        }
        String cuales = formulas.stream().map(formula -> "«" + formula + "»").collect(Collectors.joining(", "));
        return new ErrorDelVoucher(
                voucherId,
                MotivoDeError.FORMULA_INCUMPLIDA,
                "Las cifras de este vale en el archivo del liquidador no cumplen "
                        + (formulas.size() == 1 ? "la fórmula " : "las fórmulas ") + cuales
                        + " del pack: suma en lo que paga el banco, pero no entra en el cruce con el ERP.",
                List.of());
    }

    /** El error de un resultado del cruce, sin los niveles: «Sin registro» lo dice con una frase general. */
    public static Optional<ErrorDelVoucher> de(ResultadoDeCruce resultado) {
        return de(resultado, List.of());
    }

    /**
     * El error de un resultado del cruce; un vale conciliado o con un cruce propuesto no tiene.
     *
     * @param niveles los niveles con que se cruzó, para decir con qué se buscó la cuenta por cobrar (AP-272)
     */
    public static Optional<ErrorDelVoucher> de(ResultadoDeCruce resultado, List<NivelDeCruce> niveles) {
        return switch (resultado) {
            case Conciliado conciliado -> Optional.empty();
            case Propuesto propuesto -> Optional.empty();
            case SinRegistro sin ->
                Optional.of(new ErrorDelVoucher(
                        sin.voucherId(), MotivoDeError.SIN_REGISTRO, detalleSinRegistro(niveles), List.of()));
            case Colision colision ->
                Optional.of(new ErrorDelVoucher(
                        colision.voucherId(),
                        colision.causa() == CausaDeColision.SUMAN_EL_IMPORTE
                                ? MotivoDeError.PARTIDA_EN_VARIAS_LINEAS
                                : MotivoDeError.COLISION,
                        detalleDeColision(colision),
                        colision.candidatos()));
            case DiferenciaDeValor diferencia ->
                Optional.of(new ErrorDelVoucher(
                        diferencia.voucherId(),
                        MotivoDeError.DIF_VALOR_CENTAVOS,
                        detalleDeDiferencia(diferencia.diferencia()),
                        List.of(diferencia.partida())));
        };
    }

    /** Qué pasó con un vale sin registro, nivel a nivel (AP-272). */
    private static String detalleSinRegistro(List<NivelDeCruce> niveles) {
        String inicio = "No hay en el reporte del ERP ninguna cuenta por cobrar sin cruzar ";
        if (niveles.isEmpty()) {
            return inicio + "que coincida con este vale.";
        }
        StringBuilder texto = new StringBuilder(inicio)
                .append("con el mismo ")
                .append(enPalabras(niveles.getFirst().llaves()))
                .append(" que este vale");
        niveles.stream()
                .skip(1)
                .forEach(nivel -> texto.append(", ni con el mismo ").append(enPalabras(nivel.llaves())));
        return texto.append('.').toString();
    }

    /** Qué pasó, con las palabras de la analista y según la causa (AP-271). El motor nunca elige (RB-27). */
    private static String detalleDeColision(Colision colision) {
        int candidatas = colision.candidatos().size();
        String llaves = enPalabras(colision.llaves());
        return switch (colision.causa()) {
            case VARIAS_CANDIDATAS ->
                "Hay " + candidatas + " cuentas por cobrar en el ERP con el mismo " + llaves + " que este vale, y "
                        + cuantasConSuImporte(colision.conSuImporte(), candidatas) + ". El motor no elige entre ellas.";
            case REPETIDA_EN_EL_REPORTE -> {
                long veces = vecesRepetida(colision.candidatos());
                yield "La cuenta por cobrar de este vale está repetida en el reporte del ERP"
                        + (veces > 1 ? ": aparece " + veces + " veces," : ",")
                        + " con el mismo asiento e importe. El motor no sabe cuál cerrar.";
            }
            case COMPARTIDA_CON_OTRO_VALE ->
                "Otro vale del corte tiene el mismo " + llaves + ", y los dos apuntan a "
                        + (candidatas == 1
                                ? "la misma cuenta por cobrar. El motor no la asigna a ninguno."
                                : "las mismas cuentas por cobrar. El motor no las asigna a ninguno.");
            case SUMAN_EL_IMPORTE ->
                "Hay " + candidatas + " cuentas por cobrar en el ERP con el mismo " + llaves + " que este vale. Ninguna"
                        + " tiene su importe, pero juntas lo suman exactamente: puede ser el mismo cobro registrado en"
                        + " varias líneas. El motor no las concilia: lo decide la analista.";
        };
    }

    private static String cuantasConSuImporte(int conSuImporte, int candidatas) {
        if (conSuImporte == 0) {
            return "ninguna tiene su importe";
        }
        if (conSuImporte == candidatas) {
            return "las " + candidatas + " tienen su importe";
        }
        return conSuImporte + " de ellas " + (conSuImporte == 1 ? "tiene" : "tienen") + " su importe";
    }

    /** Cuántas veces aparece en las candidatas la cuenta por cobrar que se repite en el reporte. */
    private static long vecesRepetida(List<PartidaCandidata> candidatos) {
        return candidatos.stream()
                .filter(candidata -> !candidata.identidadUnica())
                .collect(Collectors.groupingBy(PartidaCandidata::identidadHash, Collectors.counting()))
                .values()
                .stream()
                .max(Long::compare)
                .orElse(0L);
    }

    /** «lote, voucher y autorización». */
    private static String enPalabras(List<String> llaves) {
        List<String> nombres = new ArrayList<>(llaves.stream()
                .map(llave -> NOMBRES_DE_LLAVES.getOrDefault(llave, llave.replace('_', ' ')))
                .toList());
        if (nombres.size() == 1) {
            return nombres.getFirst();
        }
        String ultimo = nombres.removeLast();
        return String.join(", ", nombres) + " y " + ultimo;
    }

    /**
     * El detalle de una diferencia de valor, con el signo de la bandeja: liquidador − ERP. Un valor positivo es un vale
     * mayor que su cuenta por cobrar (AP-272).
     */
    private static String detalleDeDiferencia(Money diferencia) {
        String cuanto = diferencia.esNegativo() ? diferencia.negado() + " menor" : diferencia + " mayor";
        return "Su cuenta por cobrar en el ERP tiene otro importe: el vale es " + cuanto + " (liquidador − ERP: "
                + diferencia + ").";
    }

    /**
     * Un vale que rechazó el liquidador: no entra en el cruce (DEC-008 §2.4). El detalle dice su causal y lo que el
     * catálogo del liquidador dice de ella (HU-035; CA-035-02 y CA-035-03; AP-280).
     *
     * @param causal la causal explicada; vacía si el pack decide el rechazo con otro campo
     */
    public static ErrorDelVoucher rechazo(long voucherId, Optional<CausalExplicada> causal) {
        return new ErrorDelVoucher(
                voucherId,
                MotivoDeError.RECHAZO_BANCO,
                causal.map(ErrorDelVoucher::detalleDelRechazo).orElse(RECHAZADO + FUERA_DEL_CRUCE),
                List.of());
    }

    private static String detalleDelRechazo(CausalExplicada causal) {
        String conCausal = RECHAZADO + " con la causal " + causal.codigo();
        return switch (causal) {
            case EnElCatalogo enElCatalogo -> conCausal + ", «" + enElCatalogo.descripcion() + "»" + FUERA_DEL_CRUCE;
            case SinDescripcion sinDescripcion -> conCausal + " (sin descripción en el catálogo)" + FUERA_DEL_CRUCE;
            case FueraDelCatalogo fuera ->
                conCausal + ", que no está en su catálogo de causales" + FUERA_DEL_CRUCE
                        + ". Confírmela con el liquidador";
            case SinCatalogo sinCatalogo -> conCausal + FUERA_DEL_CRUCE;
        };
    }
}
