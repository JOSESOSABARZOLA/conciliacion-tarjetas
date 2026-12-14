package com.veris.conciliacion.core.matching;

/** Por qué un vale queda con más de una cuenta por cobrar posible, para decírselo a la analista (AP-271). */
public enum CausaDeColision {
    /** Varias cuentas por cobrar tienen las llaves del vale, y ninguna o más de una tiene su importe. */
    VARIAS_CANDIDATAS,
    /** Su cuenta por cobrar está repetida en el reporte: la misma línea, con el mismo asiento e importe. */
    REPETIDA_EN_EL_REPORTE,
    /** Otro vale tiene las mismas llaves y apunta a la misma cuenta por cobrar (RB-33). */
    COMPARTIDA_CON_OTRO_VALE,
    /**
     * Varias cuentas por cobrar tienen las llaves del vale, ninguna tiene su importe y todas juntas lo suman al centavo:
     * puede ser el mismo cobro registrado en varias líneas (AP-364; EXC-03). Solo en un nivel que lo declara, y solo
     * si ninguna está repetida ni es candidata de otro vale. El motor no las concilia: lo decide la analista.
     */
    SUMAN_EL_IMPORTE
}
