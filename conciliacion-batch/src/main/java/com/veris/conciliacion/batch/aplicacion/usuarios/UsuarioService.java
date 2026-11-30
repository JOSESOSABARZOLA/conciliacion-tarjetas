package com.veris.conciliacion.batch.aplicacion.usuarios;

import com.veris.conciliacion.batch.persistencia.usuarios.UsuarioRepository;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** El dueño de {@code usuarios}. Por ahora solo da de alta; la administración de usuarios es otra historia (HU-050). */
@Service
public class UsuarioService {

    /** Los roles de persona (SEC-021); {@code SISTEMA} lo crean las semillas. */
    private static final Set<String> ROLES_DE_PERSONA = Set.of("ANALISTA", "CONTADORA", "AUDITOR", "ADMIN");

    private final UsuarioRepository usuarios;

    public UsuarioService(UsuarioRepository usuarios) {
        this.usuarios = usuarios;
    }

    /**
     * Da de alta un usuario si no existe otro con ese correo, y devuelve su identificador.
     *
     * @throws IllegalArgumentException si el rol no es de persona
     */
    @Transactional
    public long asegurar(String email, String nombre, String rol) {
        if (!ROLES_DE_PERSONA.contains(rol)) {
            throw new IllegalArgumentException("Rol de persona no válido: " + rol);
        }
        String correo = normalizar(email);
        usuarios.crearSiNoExiste(correo, nombre, rol);
        return usuarios.findByEmail(correo)
                .orElseThrow(() -> new IllegalStateException("No se pudo dar de alta " + correo))
                .getId();
    }

    /** Los correos se guardan y se buscan en minúsculas y sin espacios alrededor. */
    static String normalizar(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }
}
