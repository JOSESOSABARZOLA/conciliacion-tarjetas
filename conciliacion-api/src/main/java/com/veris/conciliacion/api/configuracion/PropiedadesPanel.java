package com.veris.conciliacion.api.configuracion;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * El panel compilado que sirve la propia aplicación en preproducción y producción (DEC-075, AP-514).
 *
 * <p>Opcional: sin ruta, la aplicación no sirve el panel, como en el perfil {@code local}, donde el panel corre con el
 * servidor de desarrollo de Angular. Se da con la variable {@code CONCILIACION_PANEL_RUTA}; la imagen la fija en la
 * carpeta donde copia el panel.
 *
 * @param ruta carpeta con el {@code index.html} del panel compilado, o vacía
 */
@ConfigurationProperties(prefix = "conciliacion.panel")
public record PropiedadesPanel(String ruta) {

    /** Si la aplicación sirve el panel. */
    public boolean activo() {
        return ruta != null && !ruta.isBlank();
    }
}
