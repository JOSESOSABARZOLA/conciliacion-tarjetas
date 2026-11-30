package com.veris.conciliacion.core.matching;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Los valores de las llaves del nivel exacto del liquidador, en el orden del pack y ya normalizados a los dos lados
 * (AP-188): un vale y una cuenta por cobrar son candidatos si sus llaves son iguales.
 *
 * @param valores un valor por llave; vacío ({@code null}) si el registro no lo trae
 */
public record LlaveDeCruce(List<String> valores) {

    public LlaveDeCruce {
        valores = Collections.unmodifiableList(new ArrayList<>(valores));
    }

    public static LlaveDeCruce de(List<String> valores) {
        return new LlaveDeCruce(valores);
    }

    /** Si trae todas las llaves: una llave vacía no busca, porque coincidiría con cualquier otra vacía. */
    public boolean completa() {
        return valores.stream().allMatch(valor -> valor != null && !valor.isBlank());
    }
}
