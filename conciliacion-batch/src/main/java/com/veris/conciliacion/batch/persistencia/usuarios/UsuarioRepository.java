package com.veris.conciliacion.batch.persistencia.usuarios;

import java.util.List;
import org.springframework.data.repository.Repository;

/** {@code usuarios}, solo lectura por ahora. Lo usa solo el servicio de usuarios (R-06). */
public interface UsuarioRepository extends Repository<Usuario, Long> {

    List<Usuario> findByRol(String rol);
}
