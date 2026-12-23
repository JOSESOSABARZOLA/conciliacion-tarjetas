package com.veris.conciliacion.api.web.comun;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

/**
 * Da a cada petición su identificador y lo devuelve en la cabecera {@code X-Request-Id} de toda respuesta, también en
 * las de error de seguridad: va antes que la cadena de Spring Security. Los registros lo llevan en {@code requestId}.
 *
 * <p>Al terminar, registra la petición (RLG-02, {@code LOGGING_AND_OBSERVABILITY.md §3.5}): método, ruta como
 * plantilla ({@code /api/v1/cortes/{id}}), estado y duración; en {@code INFO} si cambia datos o termina con error, en
 * {@code DEBUG} si es una consulta correcta. Nunca la ruta escrita, la consulta, los cuerpos ni la dirección IP (§3.6).
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class FiltroIdDePeticion extends OncePerRequestFilter {

    public static final String CABECERA = "X-Request-Id";
    public static final String CLAVE_MDC = "requestId";

    /** Lo que se registra en lugar de la ruta cuando ningún controlador la atendió, como un rechazo de seguridad. */
    static final String SIN_PLANTILLA = "(sin plantilla)";

    private static final Logger LOG = LoggerFactory.getLogger(FiltroIdDePeticion.class);

    private static final Set<String> CONSULTAS = Set.of("GET", "HEAD", "OPTIONS");

    @Override
    protected void doFilterInternal(HttpServletRequest peticion, HttpServletResponse respuesta, FilterChain cadena)
            throws ServletException, IOException {
        String id = UUID.randomUUID().toString();
        respuesta.setHeader(CABECERA, id);
        MDC.put(CLAVE_MDC, id);
        long inicio = System.nanoTime();
        boolean atendida = false;
        try {
            cadena.doFilter(peticion, respuesta);
            atendida = true;
        } finally {
            // Una excepción que sale de la cadena la convierte el contenedor en un 500
            registrar(peticion, atendida ? respuesta.getStatus() : 500, Duration.ofNanos(System.nanoTime() - inicio));
            MDC.remove(CLAVE_MDC);
        }
    }

    private static void registrar(HttpServletRequest peticion, int estado, Duration duracion) {
        String metodo = peticion.getMethod();
        boolean detalle = CONSULTAS.contains(metodo) && estado < 400;
        if (detalle ? !LOG.isDebugEnabled() : !LOG.isInfoEnabled()) {
            return;
        }
        String mensaje = "Petición terminada (RLG-02): {} {} {} en {} ms";
        Object[] datos = {metodo, plantilla(peticion), estado, duracion.toMillis()};
        if (detalle) {
            LOG.debug(mensaje, datos);
        } else {
            LOG.info(mensaje, datos);
        }
    }

    /** La ruta con la que se atendió, con sus variables sin sustituir. */
    static String plantilla(HttpServletRequest peticion) {
        return peticion.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE) instanceof String plantilla
                ? plantilla
                : SIN_PLANTILLA;
    }
}
