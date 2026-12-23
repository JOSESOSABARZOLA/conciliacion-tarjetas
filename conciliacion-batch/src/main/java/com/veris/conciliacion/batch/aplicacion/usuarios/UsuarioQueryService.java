package com.veris.conciliacion.batch.aplicacion.usuarios;

import com.veris.conciliacion.batch.persistencia.usuarios.Usuario;
import com.veris.conciliacion.batch.persistencia.usuarios.UsuarioRepository;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Consultas de los usuarios. Solo lee. */
@Service
public class UsuarioQueryService {

    private static final String ROL_SISTEMA = "SISTEMA";

    private final UsuarioRepository usuarios;

    public UsuarioQueryService(UsuarioRepository usuarios) {
        this.usuarios = usuarios;
    }

    /**
     * El usuario que firma lo que hace la aplicación sola, como la recepción automática (R__catalogos.sql).
     *
     * @throws IllegalStateException si no hay exactamente uno
     */
    /**
     * Un usuario activo, con lo que se guarda en su sesión.
     *
     * @param cambiarClave debe cambiar su contraseña antes de seguir (DEC-075); siempre falso en el perfil local
     */
    public record UsuarioActivo(long id, String nombre, String email, String rol, boolean cambiarClave) {}

    /**
     * El usuario activo con ese correo que puede abrir sesión en el panel: el técnico {@code SISTEMA} nunca puede
     * (SEC-015).
     */
    @Transactional(readOnly = true)
    public Optional<UsuarioActivo> paraIniciarSesion(String email) {
        return usuarios.findByEmail(UsuarioService.normalizar(email))
                .filter(Usuario::isActivo)
                .filter(usuario -> !ROL_SISTEMA.equals(usuario.getRol()))
                .map(UsuarioQueryService::activo);
    }

    /** El usuario de una sesión abierta, si sigue activo. */
    @Transactional(readOnly = true)
    public Optional<UsuarioActivo> activo(long id) {
        return usuarios.findById(id).filter(Usuario::isActivo).map(UsuarioQueryService::activo);
    }

    private static UsuarioActivo activo(Usuario usuario) {
        return new UsuarioActivo(
                usuario.getId(), usuario.getNombre(), usuario.getEmail(), usuario.getRol(), usuario.isCambiarClave());
    }

    /** Un usuario por su nombre, sin correo ni rol (OPA-080). */
    public record UsuarioNombre(long id, String nombre) {}

    /** Todos los usuarios, activos o no, por nombre: para elegir a quién asignar o por quién filtrar (AP-231). */
    @Transactional(readOnly = true)
    public List<UsuarioNombre> todosPorNombre() {
        return usuarios.findAllByOrderByNombreAscIdAsc().stream()
                .map(usuario -> new UsuarioNombre(usuario.getId(), usuario.getNombre()))
                .toList();
    }

    /** El nombre de cada usuario, para mostrar quién hizo algo. */
    @Transactional(readOnly = true)
    public Map<Long, String> nombres(Collection<Long> ids) {
        Map<Long, String> nombres = new HashMap<>();
        usuarios.findByIdIn(ids).forEach(usuario -> nombres.put(usuario.getId(), usuario.getNombre()));
        return nombres;
    }

    @Transactional(readOnly = true)
    public long idDelSistema() {
        List<Usuario> sistema = usuarios.findByRol(ROL_SISTEMA);
        if (sistema.size() != 1) {
            throw new IllegalStateException("Se esperaba un usuario SISTEMA y hay " + sistema.size());
        }
        return sistema.getFirst().getId();
    }

    /**
     * Lo que hace falta para comprobar una contraseña (DEC-075): solo de una persona activa, nunca del técnico
     * {@code SISTEMA}.
     *
     * @param claveHash la huella de su contraseña; nula si nunca se le dio una
     * @param bloqueadoHasta hasta cuándo dura su bloqueo por intentos fallidos; nulo si no lo tuvo
     */
    public record CuentaDeAcceso(long id, String email, String claveHash, Instant bloqueadoHasta) {}

    @Transactional(readOnly = true)
    public Optional<CuentaDeAcceso> cuentaParaAcceso(String email) {
        return usuarios.findByEmail(UsuarioService.normalizar(email))
                .filter(Usuario::isActivo)
                .filter(usuario -> !ROL_SISTEMA.equals(usuario.getRol()))
                .map(usuario -> new CuentaDeAcceso(
                        usuario.getId(), usuario.getEmail(), usuario.getClaveHash(), usuario.getBloqueadoHasta()));
    }

    /** Si hay algún administrador activo: sin él, nadie puede dar de alta usuarios (DEC-075 §2.2). */
    @Transactional(readOnly = true)
    public boolean hayAdministradorActivo() {
        return usuarios.existsByRolAndActivoTrue("ADMIN");
    }

    /** La huella de la contraseña de un usuario activo, para comprobar la actual antes de cambiarla. */
    @Transactional(readOnly = true)
    public Optional<String> claveDe(long id) {
        return usuarios.findById(id).filter(Usuario::isActivo).map(Usuario::getClaveHash);
    }

    /**
     * Un usuario tal como lo ve el administrador (SCR-020), sin su contraseña.
     *
     * @param bloqueadoHasta hasta cuándo dura su último bloqueo; puede estar en el pasado
     */
    public record UsuarioAdministrado(
            long id,
            String email,
            String nombre,
            String rol,
            boolean activo,
            boolean cambiarClave,
            Instant bloqueadoHasta) {

        /** Si está bloqueado en ese instante. */
        public boolean bloqueadoEn(Instant ahora) {
            return bloqueadoHasta != null && bloqueadoHasta.isAfter(ahora);
        }
    }

    /** Las personas usuarias, activas o no, por nombre; sin el técnico {@code SISTEMA}. */
    @Transactional(readOnly = true)
    public List<UsuarioAdministrado> administrables() {
        return usuarios.findByRolNotOrderByNombreAscIdAsc(ROL_SISTEMA).stream()
                .map(UsuarioQueryService::administrado)
                .toList();
    }

    @Transactional(readOnly = true)
    public Optional<UsuarioAdministrado> administrable(long id) {
        return usuarios.findById(id)
                .filter(usuario -> !ROL_SISTEMA.equals(usuario.getRol()))
                .map(UsuarioQueryService::administrado);
    }

    static UsuarioAdministrado administrado(Usuario usuario) {
        return new UsuarioAdministrado(
                usuario.getId(),
                usuario.getEmail(),
                usuario.getNombre(),
                usuario.getRol(),
                usuario.isActivo(),
                usuario.isCambiarClave(),
                usuario.getBloqueadoHasta());
    }
}
