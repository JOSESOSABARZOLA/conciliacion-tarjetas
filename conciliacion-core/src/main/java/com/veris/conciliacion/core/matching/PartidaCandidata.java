package com.veris.conciliacion.core.matching;

import com.veris.conciliacion.core.canonical.Money;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Una cuenta por cobrar de la carga sellada en la corrida que todavía puede cruzarse (DEC-006).
 *
 * @param id su fila ({@code partidas_abiertas_erp.id})
 * @param identidadHash su identidad de negocio: un solo cruce vivo por identidad (DEC-006 p. 2)
 * @param llaves sus valores de las llaves de todos los niveles, por el campo canónico del vale y ya normalizados
 * @param valor su importe
 * @param identidadUnica si su identidad no se repite en la carga; una repetida es candidata, pero nunca se cruza sola
 */
public record PartidaCandidata(
        long id, String identidadHash, Map<String, String> llaves, Money valor, boolean identidadUnica) {

    public PartidaCandidata {
        llaves = Collections.unmodifiableMap(new HashMap<>(llaves));
    }
}
