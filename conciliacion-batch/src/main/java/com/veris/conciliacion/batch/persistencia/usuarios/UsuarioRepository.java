package com.veris.conciliacion.batch.persistencia.usuarios;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** {@code usuarios}. Lo usan solo los servicios de usuarios (R-06). */
public interface UsuarioRepository extends Repository<Usuario, Long> {

    List<Usuario> findByRol(String rol);

    Optional<Usuario> findByEmail(String email);

    Optional<Usuario> findById(Long id);

    List<Usuario> findByIdIn(Collection<Long> ids);

    List<Usuario> findAllByOrderByNombreAscIdAsc();

    /** Da de alta un usuario si no hay otro con ese correo ({@code usuarios.email} es único). */
    @Modifying
    @Query(value = """
                    INSERT INTO usuarios (email, nombre, rol) VALUES (:email, :nombre, :rol)
                    ON CONFLICT (email) DO NOTHING
                    """, nativeQuery = true)
    int crearSiNoExiste(@Param("email") String email, @Param("nombre") String nombre, @Param("rol") String rol);
}
