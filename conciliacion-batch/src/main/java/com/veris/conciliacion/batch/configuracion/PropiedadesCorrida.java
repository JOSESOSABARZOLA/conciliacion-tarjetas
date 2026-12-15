package com.veris.conciliacion.batch.configuracion;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * La corrida de conciliación (BACKEND_COMPONENT_DESIGN §7.1). Sin el bloque la aplicación no arranca.
 *
 * @param bloque cuántos vales se escriben en cada transacción de un paso: provisional, 1.000, hasta medirlo con el
 *     conjunto sintético de 72.000 líneas (AP-191, decisión 7; BDT-19; TSK-020)
 * @param simultaneas cuántas corridas corren a la vez; las demás esperan su turno en orden de llegada (OPT-14).
 *     Opcional: 7 por omisión (documento 20 de rendimiento, D1; AP-380)
 */
@Validated
@ConfigurationProperties(prefix = "conciliacion.corrida")
public record PropiedadesCorrida(
        @NotNull(message = "es obligatorio; se da con CONCILIACION_CORRIDA_BLOQUE") @Positive
        Integer bloque,

        @DefaultValue("7") @Positive(message = "tiene que ser al menos 1; se da con CONCILIACION_CORRIDA_SIMULTANEAS")
        Integer simultaneas) {}
