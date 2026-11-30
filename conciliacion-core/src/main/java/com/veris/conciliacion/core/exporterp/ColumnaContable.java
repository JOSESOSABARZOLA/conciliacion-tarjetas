package com.veris.conciliacion.core.exporterp;

import java.util.Optional;

/**
 * Una columna de una plantilla del archivo al ERP, en su orden.
 *
 * @param nombre su nombre en el contrato del archivo
 * @param fuente de dónde sale: un campo canónico o una constante entre comillas; la provisional si la del pack está
 *     {@code POR_CONFIRMAR} (AP-192); vacía si no hay ninguna
 * @param formato el de una fecha, como {@code DD/MM/AAAA}, si el pack lo da
 */
public record ColumnaContable(String nombre, Optional<String> fuente, Optional<String> formato) {}
