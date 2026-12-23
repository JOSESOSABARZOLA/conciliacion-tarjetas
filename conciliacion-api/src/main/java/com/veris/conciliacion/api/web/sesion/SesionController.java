package com.veris.conciliacion.api.web.sesion;

import com.veris.conciliacion.api.web.comun.ErrorDeLaApi;
import com.veris.conciliacion.api.web.comun.UsuarioAutenticado;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService.UsuarioActivo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Profile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * El acceso de prueba (OPA-001; AP-192, opción A): solo existe con el perfil {@code local} y con datos sintéticos
 * (DEC-020, SEC-012). Abre la sesión del usuario activo con ese correo, sin contraseña. Fuera de {@code local} la ruta no
 * tiene controlador y responde 404.
 */
@RestController
@Profile("local")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@RequestMapping("/api/v1/auth")
public class SesionController {

    private static final Logger LOG = LoggerFactory.getLogger(SesionController.class);

    private final UsuarioQueryService usuarios;
    private final SecurityContextRepository contextos;
    private final CookieCsrfTokenRepository csrf;

    public SesionController(
            UsuarioQueryService usuarios, SecurityContextRepository contextos, CookieCsrfTokenRepository csrf) {
        this.usuarios = usuarios;
        this.contextos = contextos;
        this.csrf = csrf;
    }

    @PostMapping("/login")
    public UsuarioActualResponse iniciar(
            @Valid @RequestBody SesionIniciarRequest cuerpo,
            HttpServletRequest peticion,
            HttpServletResponse respuesta) {
        UsuarioActivo usuario = usuarios.paraIniciarSesion(cuerpo.email()).orElseThrow(() -> {
            // Nunca el correo escrito (RLG-08; SEC-101): no hay usuario del que dar el identificador
            LOG.warn("Inicio de sesión de prueba fallido (RLG-08): el correo no corresponde a ningún usuario activo");
            return new ErrorDeLaApi(401, "CREDENCIALES_NO_VALIDAS", "El correo no corresponde a ningún usuario activo");
        });
        UsuarioAutenticado autenticado = UsuarioAutenticado.de(usuario);
        peticion.getSession(true);
        peticion.changeSessionId();
        SecurityContext contexto = SecurityContextHolder.createEmptyContext();
        contexto.setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(autenticado, null, autenticado.autoridades()));
        SecurityContextHolder.setContext(contexto);
        contextos.saveContext(contexto, peticion, respuesta);
        csrf.saveToken(null, peticion, respuesta);
        LOG.info("Sesión de prueba abierta por el usuario {} (RLG-08)", usuario.id());
        return UsuarioActualResponse.de(usuario);
    }
}
