package com.veris.conciliacion.core.calculation;

import java.util.Optional;

/**
 * Lo que dice el catálogo del liquidador de la causal de un vale rechazado (HU-035; CA-035-02 y CA-035-03; AP-280).
 * Una sola regla para la bandeja de errores y para el reporte al banco.
 */
public sealed interface CausalExplicada {

    /** El código de la causal, como vino en el archivo, sin espacios. */
    String codigo();

    /** La causal está en el catálogo y tiene descripción. */
    record EnElCatalogo(String codigo, String descripcion) implements CausalExplicada {}

    /** La causal está en el catálogo, pero su descripción no dice nada (D3 de AP-280). */
    record SinDescripcion(String codigo) implements CausalExplicada {}

    /** El liquidador tiene catálogo y la causal no está en él: el vale se rechaza igual y queda observado (D1). */
    record FueraDelCatalogo(String codigo) implements CausalExplicada {}

    /** El pack del liquidador no tiene catálogo de causales. */
    record SinCatalogo(String codigo) implements CausalExplicada {}

    /** Sin causal: el pack decide el rechazo con otro campo. */
    static Optional<CausalExplicada> de(String causal, Optional<CatalogoDeCausales> catalogo) {
        if (causal == null || causal.isBlank()) {
            return Optional.empty();
        }
        String codigo = causal.strip();
        if (catalogo.isEmpty()) {
            return Optional.of(new SinCatalogo(codigo));
        }
        return Optional.of(catalogo.get()
                .buscar(codigo)
                .<CausalExplicada>map(encontrada -> encontrada.tieneDescripcion()
                        ? new EnElCatalogo(codigo, encontrada.descripcion())
                        : new SinDescripcion(codigo))
                .orElseGet(() -> new FueraDelCatalogo(codigo)));
    }
}
