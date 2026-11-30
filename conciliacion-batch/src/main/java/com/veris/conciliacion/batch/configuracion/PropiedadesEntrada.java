package com.veris.conciliacion.batch.configuracion;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Límites de los archivos de entrada, que son no confiables (DEC-014; SEC-050). Los valores son provisionales hasta
 * medirlos (AP-188, decisión 5; TSK-020): sin ellos la aplicación no arranca.
 *
 * @param tamano tamaño máximo de un archivo, en bytes
 * @param filas número máximo de filas de una hoja de Excel, cabecera incluida (DEC-014; SEC-052)
 * @param zip límites de un ZIP
 */
@Validated
@ConfigurationProperties(prefix = "conciliacion.entrada")
public record PropiedadesEntrada(
        @NotNull(message = "es obligatorio; se da con CONCILIACION_ENTRADA_TAMANO") @Positive
        Long tamano,

        @NotNull(message = "es obligatorio; se da con CONCILIACION_ENTRADA_FILAS") @Positive
        Integer filas,

        @NotNull(message = "son obligatorios; se dan con CONCILIACION_ENTRADA_ZIP_*") @Valid
        Zip zip) {

    /**
     * @param miembros número máximo de archivos dentro de un ZIP
     * @param descomprimido suma máxima de los archivos descomprimidos, en bytes
     * @param relacion relación máxima entre lo descomprimido y el ZIP, contra las bombas de descompresión
     */
    public record Zip(
            @NotNull(message = "es obligatorio; se da con CONCILIACION_ENTRADA_ZIP_MIEMBROS") @Positive
            Integer miembros,

            @NotNull(message = "es obligatorio; se da con CONCILIACION_ENTRADA_ZIP_DESCOMPRIMIDO") @Positive
            Long descomprimido,

            @NotNull(message = "es obligatoria; se da con CONCILIACION_ENTRADA_ZIP_RELACION") @Positive
            Integer relacion) {}
}
