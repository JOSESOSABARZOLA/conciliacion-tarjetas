package com.veris.conciliacion.core.pack;

import java.util.Optional;
import java.util.regex.Pattern;

/** Los tipos de archivo de un pack y el esquema de cada uno (DOC-013 §3.1.1; AP-186 para el pack común). */
enum TipoArchivo {
    BANK("bank.schema.json"),
    LAYOUT("layout.schema.json"),
    MATCHING("matching.schema.json"),
    CALCULOS("calculos.schema.json"),
    CONTABILIZACION("contabilizacion.schema.json"),
    COMMON("common.schema.json"),
    CAMPOS_CANONICOS("campos-canonicos.schema.json"),
    FERIADOS("feriados.schema.json");

    private static final Pattern LAYOUT_RUTA = Pattern.compile("layouts/[a-z0-9][a-z0-9-]*\\.yaml");
    private static final Pattern FERIADOS_RUTA = Pattern.compile("feriados-[a-z0-9-]+\\.yaml");

    private final String esquema;

    TipoArchivo(String esquema) {
        this.esquema = esquema;
    }

    String esquema() {
        return esquema;
    }

    /** El tipo de un archivo según su ruta dentro del pack; vacío si el archivo no pertenece a un pack. */
    static Optional<TipoArchivo> de(AmbitoPack ambito, String ruta) {
        if (LAYOUT_RUTA.matcher(ruta).matches()) {
            return Optional.of(LAYOUT);
        }
        return ambito == AmbitoPack.LIQUIDADOR ? deLiquidador(ruta) : deComun(ruta);
    }

    private static Optional<TipoArchivo> deLiquidador(String ruta) {
        return switch (ruta) {
            case "bank.yaml" -> Optional.of(BANK);
            case "matching.yaml" -> Optional.of(MATCHING);
            case "calculos.yaml" -> Optional.of(CALCULOS);
            case "contabilizacion.yaml" -> Optional.of(CONTABILIZACION);
            default -> Optional.empty();
        };
    }

    private static Optional<TipoArchivo> deComun(String ruta) {
        if ("common.yaml".equals(ruta)) {
            return Optional.of(COMMON);
        }
        if ("campos-canonicos.yaml".equals(ruta)) {
            return Optional.of(CAMPOS_CANONICOS);
        }
        return FERIADOS_RUTA.matcher(ruta).matches() ? Optional.of(FERIADOS) : Optional.empty();
    }
}
