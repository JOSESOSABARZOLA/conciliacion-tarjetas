package com.veris.conciliacion.core.matching;

import java.util.List;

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
 */
public record NivelDeCruce(
        String id, boolean debil, List<String> llaves, boolean requiereConfirmacion, boolean variasLineas) {

    /** Un nivel que no señala las varias líneas. */
    public NivelDeCruce(String id, boolean debil, List<String> llaves, boolean requiereConfirmacion) {
        this(id, debil, llaves, requiereConfirmacion, false);
    }

    public NivelDeCruce {
        llaves = List.copyOf(llaves);
        if (id == null || id.isBlank() || llaves.isEmpty()) {
            throw new IllegalArgumentException("Un nivel de cruce necesita su id y al menos una llave");
        }
        if (debil && !requiereConfirmacion) {
            throw new IllegalArgumentException("El nivel débil " + id + " exige la confirmación de una persona (D-3)");
        }
    }
}
