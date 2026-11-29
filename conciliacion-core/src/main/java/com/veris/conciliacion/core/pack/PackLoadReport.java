package com.veris.conciliacion.core.pack;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Resultado de cargar todos los packs (DOC-013 §3.2.2). Un pack roto nunca detiene la carga: queda deshabilitado
 * con sus errores y los demás siguen (RNF-014).
 *
 * @param comun el pack común, si es válido; sin él no se habilita ningún liquidador
 * @param habilitados los packs de liquidador válidos, por código de banco
 * @param deshabilitados los errores de cada pack inválido, por carpeta; el común aparece como {@code common}
 * @param advertencias los avisos de los packs válidos: lo que queda por confirmar y lo pendiente de compilar
 */
public record PackLoadReport(
        Optional<BankPack> comun,
        Map<String, BankPack> habilitados,
        Map<String, List<PackValidationError>> deshabilitados,
        List<PackValidationError> advertencias) {

    public PackLoadReport {
        habilitados = Map.copyOf(habilitados);
        deshabilitados = Map.copyOf(deshabilitados);
        advertencias = List.copyOf(advertencias);
    }
}
