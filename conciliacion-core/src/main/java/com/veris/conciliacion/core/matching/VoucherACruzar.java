package com.veris.conciliacion.core.matching;

import com.veris.conciliacion.core.canonical.Money;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Un vale de la corrida, con lo que necesita el cruce.
 *
 * @param id su identificador ({@code transacciones_canonicas.id})
 * @param llaves sus valores de las llaves de todos los niveles, por campo canónico y ya normalizados; vacío
 *     ({@code null}) el que no trae
 * @param valor el total del vale
 */
public record VoucherACruzar(long id, Map<String, String> llaves, Money valor) {

    public VoucherACruzar {
        llaves = Collections.unmodifiableMap(new HashMap<>(llaves));
    }
}
