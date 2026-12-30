package com.veris.conciliacion.core.matching;

import java.util.List;
import java.util.OptionalInt;

/**
 * Un nivel del cruce de un liquidador, como lo declara su pack ({@code matching.niveles}; DOC-013 §3.2.3). Los niveles
 * se aplican en su orden y cada uno busca solo lo que los anteriores no cruzaron.
 *
 * @param id el identificador del nivel: es la regla con que se registra cada cruce (CA-019-02)
 * @param debil si es un nivel débil: sus cruces se registran como débiles
 * @param llaves los campos canónicos que deben coincidir, todos y por igualdad exacta
 * @param requiereConfirmacion si sus cruces se proponen para que los confirme una persona (RB-26), en lugar de
 *     conciliar solos
 * @param variasLineas si señala el vale registrado en AX en varias líneas: varias candidatas con sus llaves, ninguna
 *     con su importe, que juntas lo suman al centavo; no las concilia, lo decide la analista (AP-364; EXC-03)
 * @param margenDeFecha cuántos días pueden separar, antes o después, la fecha del vale y la de la cuenta por cobrar para
 *     conciliar sin una persona (AP-402); vacío si el nivel no mira la fecha
 * @param unicaPor los campos que ninguna otra cuenta por cobrar libre puede compartir con el vale para conciliarlo sin
 *     una persona; si otra los comparte, se propone (AP-542). Vacío si el nivel no lo exige
 * @param conDato los campos que el vale y la cuenta por cobrar tienen que traer para conciliar sin una persona, aunque no
 *     coincidan; si falta alguno, se propone (AP-542). Vacío si el nivel no lo exige
 */
public record NivelDeCruce(
        String id,
        boolean debil,
        List<String> llaves,
        boolean requiereConfirmacion,
        boolean variasLineas,
        OptionalInt margenDeFecha,
        List<String> unicaPor,
        List<String> conDato) {

    /** El campo canónico de la fecha que compara el margen; en la cuenta por cobrar, su fecha de registro. */
    public static final String FECHA_DEL_VALE = "fecha_vale";

    /** El campo canónico del total del vale; en la cuenta por cobrar, su importe. */
    public static final String VALOR_DEL_VALE = "valor_total";

    /** Un nivel que concilia sin exigir nada más que sus llaves y, si lo tiene, su margen de fecha. */
    public NivelDeCruce(
            String id,
            boolean debil,
            List<String> llaves,
            boolean requiereConfirmacion,
            boolean variasLineas,
            OptionalInt margenDeFecha) {
        this(id, debil, llaves, requiereConfirmacion, variasLineas, margenDeFecha, List.of(), List.of());
    }

    /** Un nivel que no mira la fecha. */
    public NivelDeCruce(
            String id, boolean debil, List<String> llaves, boolean requiereConfirmacion, boolean variasLineas) {
        this(id, debil, llaves, requiereConfirmacion, variasLineas, OptionalInt.empty());
    }

    /** Un nivel que no señala las varias líneas. */
    public NivelDeCruce(String id, boolean debil, List<String> llaves, boolean requiereConfirmacion) {
        this(id, debil, llaves, requiereConfirmacion, false);
    }

    public NivelDeCruce {
        llaves = List.copyOf(llaves);
        unicaPor = List.copyOf(unicaPor);
        conDato = List.copyOf(conDato);
        if (id == null || id.isBlank() || llaves.isEmpty()) {
            throw new IllegalArgumentException("Un nivel de cruce necesita su id y al menos una llave");
        }
        if (debil && !requiereConfirmacion) {
            throw new IllegalArgumentException("El nivel débil " + id + " exige la confirmación de una persona (D-3)");
        }
        if (margenDeFecha.isPresent() && margenDeFecha.getAsInt() < 0) {
            throw new IllegalArgumentException("El margen de fecha del nivel " + id + " no puede ser negativo");
        }
    }
}
