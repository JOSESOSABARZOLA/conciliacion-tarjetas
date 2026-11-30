package com.veris.conciliacion.api.web.comun;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Da a cada petición su identificador y lo devuelve en la cabecera {@code X-Request-Id} de toda respuesta, también en
 * las de error de seguridad: va antes que la cadena de Spring Security. Los registros lo llevan en {@code requestId}.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class FiltroIdDePeticion extends OncePerRequestFilter {

    public static final String CABECERA = "X-Request-Id";
    public static final String CLAVE_MDC = "requestId";

    @Override
    protected void doFilterInternal(HttpServletRequest peticion, HttpServletResponse respuesta, FilterChain cadena)
            throws ServletException, IOException {
        String id = UUID.randomUUID().toString();
        respuesta.setHeader(CABECERA, id);
        MDC.put(CLAVE_MDC, id);
        try {
            cadena.doFilter(peticion, respuesta);
        } finally {
            MDC.remove(CLAVE_MDC);
        }
    }
}
