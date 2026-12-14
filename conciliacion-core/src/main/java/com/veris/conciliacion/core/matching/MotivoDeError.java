package com.veris.conciliacion.core.matching;

/**
 * Los motivos con que la corrida registra lo no cruzado, del catálogo de {@code motivos_error} (HU-036). Son los de la
 * V4 §4.6 que hoy puede decidir el cruce, más el del vale que no cumple las fórmulas de su pack; el catálogo ampliado
 * sigue pendiente (G-24).
 */
public enum MotivoDeError {
    SIN_REGISTRO,
    COLISION,
    DIF_VALOR_CENTAVOS,
    RECHAZO_BANCO,
    /**
     * Las cifras del vale en el archivo del liquidador no cumplen las fórmulas que su pack pide verificar (DIN-14): lo
     * registra la preparación, y el vale no entra en el cruce con las cuentas por cobrar ni en el reproceso, aunque sí
     * suma en lo que paga el banco (AP-293, D-P2 a).
     */
    FORMULA_INCUMPLIDA,
    /**
     * Varias cuentas por cobrar con las llaves del vale que juntas suman su importe (AP-364; EXC-03): la analista revisa
     * y decide si las concilia con él.
     */
    PARTIDA_EN_VARIAS_LINEAS
}
