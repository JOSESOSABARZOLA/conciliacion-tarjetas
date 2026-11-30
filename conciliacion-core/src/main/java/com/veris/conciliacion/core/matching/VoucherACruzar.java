package com.veris.conciliacion.core.matching;

import com.veris.conciliacion.core.canonical.Money;

/**
 * Un vale de la corrida, con lo que necesita el cruce.
 *
 * @param id su identificador ({@code transacciones_canonicas.id})
 * @param llave sus llaves de cruce
 * @param valor el total del vale
 */
public record VoucherACruzar(long id, LlaveDeCruce llave, Money valor) {}
