package com.veris.conciliacion.api.web.sesion;

import com.veris.conciliacion.api.web.comun.UsuarioAutenticado;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.stereotype.Component;

/**
 * Abre la sesión en el servidor de quien ya se identificó, igual en el acceso de prueba y en el de contraseña (DEC-021):
 * identificador de sesión nuevo, contra la fijación de sesión, y token antifalsificación nuevo (PAP-06).
 */
@Component
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class AperturaDeSesion {

    private final SecurityContextRepository contextos;
    private final CookieCsrfTokenRepository csrf;

    public AperturaDeSesion(SecurityContextRepository contextos, CookieCsrfTokenRepository csrf) {
        this.contextos = contextos;
        this.csrf = csrf;
    }

    public void abrir(UsuarioAutenticado usuario, HttpServletRequest peticion, HttpServletResponse respuesta) {
        peticion.getSession(true);
        peticion.changeSessionId();
        guardar(usuario, peticion, respuesta);
        csrf.saveToken(null, peticion, respuesta);
    }

    /** Cambia lo que la sesión abierta sabe del usuario, como que ya cambió su contraseña. */
    public void actualizar(UsuarioAutenticado usuario, HttpServletRequest peticion, HttpServletResponse respuesta) {
        guardar(usuario, peticion, respuesta);
    }

    private void guardar(UsuarioAutenticado usuario, HttpServletRequest peticion, HttpServletResponse respuesta) {
        SecurityContext contexto = SecurityContextHolder.createEmptyContext();
        contexto.setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(usuario, null, usuario.autoridades()));
        SecurityContextHolder.setContext(contexto);
        contextos.saveContext(contexto, peticion, respuesta);
    }
}
