package com.veris.conciliacion.api.integracion.web;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;

import com.veris.conciliacion.api.web.comun.UsuarioAutenticado;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioService;
import java.util.Locale;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** Usuarios sintéticos de las pruebas de la API, con el correo en el dominio {@code .invalid}, que no existe. */
final class UsuariosDePrueba {

    private UsuariosDePrueba() {}

    /** Una sesión del rol indicado, como la que deja el inicio de sesión. */
    static RequestPostProcessor sesion(UsuarioService usuarios, String rol) {
        String correo = rol.toLowerCase(Locale.ROOT) + ".pruebas@sintetico.invalid";
        long id = usuarios.asegurar(correo, "Prueba " + rol, rol);
        UsuarioAutenticado usuario = new UsuarioAutenticado(id, "Prueba " + rol, rol);
        return authentication(UsernamePasswordAuthenticationToken.authenticated(usuario, null, usuario.autoridades()));
    }
}
