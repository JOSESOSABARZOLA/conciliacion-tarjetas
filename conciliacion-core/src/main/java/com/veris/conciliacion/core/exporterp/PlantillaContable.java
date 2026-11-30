package com.veris.conciliacion.core.exporterp;

import java.util.List;

/**
 * Una plantilla del archivo al ERP del pack de un liquidador ({@code contabilizacion.plantillas}).
 *
 * @param id su identificador en el pack
 * @param tipo {@code cxc}, {@code partidas_bancarias}…
 * @param columnas en el orden fijo del archivo
 */
public record PlantillaContable(String id, String tipo, List<ColumnaContable> columnas) {

    public PlantillaContable {
        columnas = List.copyOf(columnas);
    }
}
