package com.veris.conciliacion.core.matching;

/**
 * Por qué un vale no se concilió con las cuentas por cobrar, para los archivos que revisa la analista (AP-401). Se
 * decide después del cruce y solo informa: no cambia ningún resultado. El orden es el de las reglas: vale la primera
 * que se cumple.
 */
public enum CausaDeRechazo {
    /** El liquidador lo rechazó: no entra en el cruce. */
    RECHAZO_LIQUIDADOR,
    /** Sus cifras no cumplen las fórmulas del pack (DIN-14): no entra en el cruce. */
    FORMULA_INCUMPLIDA,
    /** Hay más de una cuenta por cobrar, o más de un vale, con el mismo lote, vale, valor y fecha. */
    AMBIGUO,
    /** El mismo lote, vale y valor, con otra fecha. */
    SOLO_FECHA,
    /** Varias cuentas por cobrar del mismo lote y vale que juntas suman exactamente su valor. */
    COBRO_DIVIDIDO,
    /** El mismo lote y vale, con otro valor. */
    VALOR_DISTINTO,
    /** El mismo lote, valor y fecha, con otro vale: un posible vale mal digitado. */
    VALE_DISTINTO,
    /** Ninguna de las anteriores. */
    SIN_REGISTRO_AX
}
