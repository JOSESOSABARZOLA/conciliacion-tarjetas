package com.veris.conciliacion.api.configuracion;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.PathResourceResolver;

/**
 * Sirve el panel compilado desde la misma aplicación y el mismo puerto (DEC-075, punto 4; DEC-004): una sola imagen,
 * sin un servidor web aparte.
 *
 * <p>Un archivo del panel que existe se devuelve tal cual. Cualquier otra ruta que no empiece por {@code /api} devuelve
 * el {@code index.html}, para que el enrutador del panel resuelva sus pantallas al recargar o al abrir un enlace. Lo que
 * empieza por {@code /api} nunca devuelve el panel: una ruta de la API que no existe sigue respondiendo con su error.
 */
@Configuration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnExpression("'${conciliacion.panel.ruta:}' != ''")
public class PanelConfig implements WebMvcConfigurer {

    private static final String INDICE = "index.html";

    private final Path carpeta;

    public PanelConfig(PropiedadesPanel panel) {
        this.carpeta = Path.of(panel.ruta()).toAbsolutePath().normalize();
        if (!Files.isRegularFile(carpeta.resolve(INDICE))) {
            throw new IllegalStateException(
                    "CONCILIACION_PANEL_RUTA no contiene el index.html del panel compilado: " + carpeta);
        }
    }

    /** La raíz no pasa por los manejadores de recursos: se reenvía al índice. */
    @Override
    public void addViewControllers(ViewControllerRegistry registro) {
        registro.addViewController("/").setViewName("forward:/" + INDICE);
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registro) {
        registro.addResourceHandler("/**")
                .addResourceLocations(carpeta.toUri().toString())
                // El panel se vuelve a pedir en cada carga; los archivos con huella en el nombre cambian de nombre
                // cuando cambian (outputHashing en angular.json)
                .setCacheControl(CacheControl.noCache())
                .resourceChain(true)
                .addResolver(new ResolutorDelPanel());
    }

    /** Devuelve el archivo pedido si existe y, si no, el índice del panel; nunca para la API. */
    static final class ResolutorDelPanel extends PathResourceResolver {

        @Override
        protected Resource getResource(String ruta, Resource ubicacion) throws IOException {
            if (ruta.equals("api") || ruta.startsWith("api/")) {
                return null;
            }
            Resource pedido = super.getResource(ruta, ubicacion);
            return pedido != null ? pedido : super.getResource(INDICE, ubicacion);
        }
    }
}
