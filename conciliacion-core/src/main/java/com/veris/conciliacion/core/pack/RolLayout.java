package com.veris.conciliacion.core.pack;

import java.util.Arrays;
import java.util.Optional;

/** Qué insumo describe un layout ({@code layout.rol} en {@code layout.schema.json}). */
public enum RolLayout {
    LIQUIDACION_ADQUIRENTE("liquidacion_adquirente"),
    COMPLEMENTO_LIQUIDACION("complemento_liquidacion"),
    ESTADO_CUENTA("estado_cuenta"),
    PARTIDAS_ABIERTAS("partidas_abiertas"),
    FACTURAS_SRI("facturas_sri");

    private final String valor;

    RolLayout(String valor) {
        this.valor = valor;
    }

    /** El valor tal como se escribe en el pack. */
    public String valor() {
        return valor;
    }

    static Optional<RolLayout> de(String valor) {
        return Arrays.stream(values()).filter(rol -> rol.valor.equals(valor)).findFirst();
    }
}
