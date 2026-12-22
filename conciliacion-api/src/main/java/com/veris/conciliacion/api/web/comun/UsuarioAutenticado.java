package com.veris.conciliacion.api.web.comun;

import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService.UsuarioActivo;
import java.io.Serializable;
import java.util.List;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/** Quién está en la sesión: lo que se guarda en ella, sin contraseña ni datos de más. */
public record UsuarioAutenticado(long id, String nombre, String rol, boolean cambiarClave) implements Serializable {

    /** Sin contraseña que cambiar: el acceso de prueba del perfil local y las pruebas. */
    public UsuarioAutenticado(long id, String nombre, String rol) {
        this(id, nombre, rol, false);
    }

    public static UsuarioAutenticado de(UsuarioActivo usuario) {
        return new UsuarioAutenticado(usuario.id(), usuario.nombre(), usuario.rol(), usuario.cambiarClave());
    }

    /** El rol como autoridad de Spring Security: {@code ROLE_<rol>}. */
    public List<GrantedAuthority> autoridades() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + rol));
    }
}
