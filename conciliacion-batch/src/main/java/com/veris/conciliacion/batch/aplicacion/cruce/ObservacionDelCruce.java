package com.veris.conciliacion.batch.aplicacion.cruce;

import java.util.List;
import java.util.Optional;

/**
 * Lo que hay que observar de un cruce que el motor concilió solo aunque la autorización del vale no es la de la cuenta
 * por cobrar (AP-542). Solo lo dice: el vale ya está conciliado.
 */
public final class ObservacionDelCruce {

    /** Lo mismo, sin los números, para los archivos que agrupan los cruces por su regla. */
    public static final String SIN_NUMEROS =
            "la autorización no coincide; el lote, el voucher, el valor y la fecha sí coinciden";

    private static final String AUTORIZACION = "autorizacion";
    private static final String EXACTO = "EXACTO";
    private static final String CONFIRMADO = "CONFIRMADO";

    private ObservacionDelCruce() {}

    /**
     * @param noCoinciden los datos del vale que no coinciden con los de la cuenta por cobrar
     * @return vacío si el cruce no lo concilió el motor o si su única diferencia no es la autorización
     */
    public static Optional<String> de(
            String tipo, String estado, List<String> noCoinciden, String delVale, String delErp) {
        if (!EXACTO.equals(tipo) || !CONFIRMADO.equals(estado) || !noCoinciden.equals(List.of(AUTORIZACION))) {
            return Optional.empty();
        }
        return Optional.of("La autorización no coincide (" + (delVale == null ? "sin autorización" : delVale)
                + " en el vale, " + (delErp == null ? "sin autorización" : delErp)
                + " en el ERP). Lote, voucher, valor y fecha sí coinciden.");
    }
}
