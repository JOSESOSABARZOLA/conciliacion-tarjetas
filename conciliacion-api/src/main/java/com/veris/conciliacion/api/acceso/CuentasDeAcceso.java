package com.veris.conciliacion.api.acceso;

import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService.CuentaDeAcceso;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioService;
import com.veris.conciliacion.core.puertos.Reloj;
import java.util.List;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsPasswordService;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

/**
 * Las cuentas propias vistas por Spring Security (DEC-075): solo personas activas con contraseña. Una cuenta bloqueada
 * por intentos fallidos se rechaza antes de mirar la contraseña. Si la huella guardada es de parámetros más débiles,
 * Spring Security la renueva al entrar (DEC-076 §2.3).
 */
public final class CuentasDeAcceso implements UserDetailsService, UserDetailsPasswordService {

    private final UsuarioQueryService consultas;
    private final UsuarioService usuarios;
    private final Reloj reloj;

    public CuentasDeAcceso(UsuarioQueryService consultas, UsuarioService usuarios, Reloj reloj) {
        this.consultas = consultas;
        this.usuarios = usuarios;
        this.reloj = reloj;
    }

    @Override
    public UserDetails loadUserByUsername(String email) {
        CuentaDeAcceso cuenta = consultas
                .cuentaParaAcceso(email)
                .filter(encontrada -> encontrada.claveHash() != null)
                .orElseThrow(() -> new UsernameNotFoundException("Sin cuenta con contraseña"));
        boolean bloqueada =
                cuenta.bloqueadoHasta() != null && cuenta.bloqueadoHasta().isAfter(reloj.ahora());
        return User.withUsername(cuenta.email())
                .password(cuenta.claveHash())
                .authorities(List.of())
                .accountLocked(bloqueada)
                .build();
    }

    @Override
    public UserDetails updatePassword(UserDetails usuario, String nuevaHuella) {
        consultas
                .cuentaParaAcceso(usuario.getUsername())
                .ifPresent(cuenta -> usuarios.renovarHuella(cuenta.id(), nuevaHuella));
        return User.withUserDetails(usuario).password(nuevaHuella).build();
    }
}
