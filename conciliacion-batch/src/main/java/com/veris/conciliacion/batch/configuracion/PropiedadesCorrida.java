package com.veris.conciliacion.batch.configuracion;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * La corrida de conciliación (BACKEND_COMPONENT_DESIGN §7.1). Sin estos valores la aplicación no arranca.
 *
 * @param bloque cuántos vales se escriben en cada transacción de un paso: provisional, 1.000, hasta medirlo con el
 *     conjunto sintético de 72.000 líneas (AP-191, decisión 7; BDT-19; TSK-020)
 */
@Validated
@ConfigurationProperties(prefix = "conciliacion.corrida")
public record PropiedadesCorrida(
        @NotNull(message = "es obligatorio; se da con CONCILIACION_CORRIDA_BLOQUE") @Positive
        Integer bloque) {}
