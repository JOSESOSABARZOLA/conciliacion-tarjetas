package com.veris.conciliacion.core.matching;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Los valores de las llaves de un nivel del cruce, en el orden del pack y ya normalizados a los dos lados (AP-188): un
 * vale y una cuenta por cobrar son candidatos en ese nivel si sus llaves son iguales.
 *
 * @param valores un valor por llave; vacío ({@code null}) si el registro no lo trae
 */
public record LlaveDeCruce(List<String> valores) {

    public LlaveDeCruce {
        valores = Collections.unmodifiableList(new ArrayList<>(valores));
    }

    /** La llave de un registro en un nivel: sus valores de las llaves de ese nivel, en su orden. */
    public static LlaveDeCruce de(Map<String, String> valores, NivelDeCruce nivel) {
        return de(valores, nivel.llaves());
    }

    /** La llave de un registro con unos campos: sus valores, en ese orden. */
    static LlaveDeCruce de(Map<String, String> valores, List<String> campos) {
        List<String> delRegistro = new ArrayList<>();
        for (String campo : campos) {
            delRegistro.add(valores.get(campo));
        }
        return new LlaveDeCruce(delRegistro);
    }

    /** Si trae todas las llaves: una llave vacía no busca, porque coincidiría con cualquier otra vacía. */
    public boolean completa() {
        return valores.stream().allMatch(valor -> valor != null && !valor.isBlank());
    }
}
