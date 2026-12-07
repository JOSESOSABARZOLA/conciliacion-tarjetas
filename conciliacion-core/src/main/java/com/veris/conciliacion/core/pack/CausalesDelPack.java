package com.veris.conciliacion.core.pack;

import com.veris.conciliacion.core.calculation.CatalogoDeCausales;
import com.veris.conciliacion.core.calculation.ReglaDeRechazo;
import com.veris.conciliacion.core.canonical.CamposCanonicos;
import com.veris.conciliacion.core.expresiones.EvaluadorPropio;
import com.veris.conciliacion.core.expresiones.TipoValor;
import com.veris.conciliacion.core.expresiones.Valor;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import tools.jackson.databind.JsonNode;

/**
 * El catálogo de causales de rechazo de un pack (calculos.rechazos.catalogo_causales; AP-280).
 *
 * <ul>
 *   <li><b>V1:</b> ningún código se repite, comparados como los compara el motor ({@link CatalogoDeCausales#normalizar}).
 *   <li><b>V10:</b> cada causal del catálogo, sola, cumple la condición de rechazo. Si no, el catálogo y la regla se
 *       contradicen: un vale con esa causal no se apartaría del cruce.
 * </ul>
 */
final class CausalesDelPack {

    private static final String RECHAZOS = "/calculos/rechazos";
    private static final String CAUSALES = RECHAZOS + "/catalogo_causales/causales/";

    private CausalesDelPack() {}

    static void revisar(PackLeido pack, CamposCanonicos campos, Hallazgos hallazgos) {
        pack.unico(TipoArchivo.CALCULOS).ifPresent(calculos -> {
            JsonNode rechazos = calculos.getValue().path("calculos").path("rechazos");
            JsonNode causales = rechazos.path("catalogo_causales").path("causales");
            if (!causales.isArray()) {
                return;
            }
            Optional<ReglaDeRechazo> regla = regla(rechazos, campos);
            String columna = Recorrido.texto(rechazos.path("columna_causal"));
            Map<String, Integer> vistos = new HashMap<>();
            for (int i = 0; i < causales.size(); i++) {
                String codigo = Recorrido.texto(causales.get(i).path("codigo"));
                String ruta = CAUSALES + i + "/codigo";
                Integer anterior = vistos.putIfAbsent(CatalogoDeCausales.normalizar(codigo), i);
                if (anterior != null) {
                    hallazgos.error(
                            "V1",
                            calculos.getKey(),
                            ruta,
                            "La causal " + codigo + " ya está en el catálogo (" + CAUSALES + anterior + ")");
                } else if (regla.isPresent()
                        && !regla.get()
                                .esRechazo(Map.of(
                                        columna,
                                        valor(codigo, campos.tiposDeExpresion().get(columna))))) {
                    hallazgos.error(
                            "V10",
                            calculos.getKey(),
                            ruta,
                            "La causal " + codigo + " del catálogo no cumple la condición de rechazo: un vale con ella"
                                    + " no se apartaría del cruce");
                }
            }
        });
    }

    /** La regla del pack, si su condición está confirmada y compila (si no compila, V10 ya lo dice). */
    private static Optional<ReglaDeRechazo> regla(JsonNode rechazos, CamposCanonicos campos) {
        String condicion = Recorrido.texto(rechazos.path("condicion"));
        if (condicion == null || !LayoutDelPack.confirmado(condicion)) {
            return Optional.empty();
        }
        try {
            return Optional.of(ReglaDeRechazo.de(new EvaluadorPropio(), condicion, campos.tiposDeExpresion()));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /** El código como lo lee el motor en un vale: texto o número, según el tipo canónico de la columna de la causal. */
    private static Valor valor(String codigo, TipoValor tipo) {
        if (tipo == TipoValor.NUMERO) {
            try {
                return Valor.numero(new BigDecimal(codigo));
            } catch (NumberFormatException e) {
                return Valor.texto(codigo);
            }
        }
        return Valor.texto(CatalogoDeCausales.normalizar(codigo));
    }
}
