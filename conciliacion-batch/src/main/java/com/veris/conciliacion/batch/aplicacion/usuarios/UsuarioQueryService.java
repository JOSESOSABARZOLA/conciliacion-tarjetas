package com.veris.conciliacion.batch.aplicacion.usuarios;

import com.veris.conciliacion.batch.persistencia.usuarios.Usuario;
import com.veris.conciliacion.batch.persistencia.usuarios.UsuarioRepository;
import java.util.List;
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
    @Transactional(readOnly = true)
    public long idDelSistema() {
        List<Usuario> sistema = usuarios.findByRol(ROL_SISTEMA);
        if (sistema.size() != 1) {
            throw new IllegalStateException("Se esperaba un usuario SISTEMA y hay " + sistema.size());
        }
        return sistema.getFirst().getId();
    }
}
