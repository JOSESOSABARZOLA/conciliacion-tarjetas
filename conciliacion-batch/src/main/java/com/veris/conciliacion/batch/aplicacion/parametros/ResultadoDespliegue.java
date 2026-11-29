package com.veris.conciliacion.batch.aplicacion.parametros;

import com.veris.conciliacion.core.pack.PackValidationError;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * El estado de los packs tras un despliegue. Un pack deshabilitado no impide arrancar ni afecta a los demás
 * (RNF-014): su banco no se puede conciliar hasta que se corrija.
 *
 * @param comun el pack común, si quedó habilitado
 * @param habilitados los packs de liquidador habilitados, por código de banco
 * @param deshabilitados los motivos de cada pack deshabilitado, por carpeta; el común aparece como {@code common}
 * @param avisos lo que queda por confirmar o por compilar en los packs habilitados
 */
public record ResultadoDespliegue(
        Optional<PackDesplegado> comun,
        Map<String, PackDesplegado> habilitados,
        Map<String, List<PackValidationError>> deshabilitados,
        List<PackValidationError> avisos) {

    public ResultadoDespliegue {
        habilitados = Map.copyOf(habilitados);
        deshabilitados = Map.copyOf(deshabilitados);
        avisos = List.copyOf(avisos);
    }

    static ResultadoDespliegue vacio() {
        return new ResultadoDespliegue(Optional.empty(), Map.of(), Map.of(), List.of());
    }
}
