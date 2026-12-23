package com.veris.conciliacion.batch.persistencia.usuarios;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Lock;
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

    /** Las personas usuarias, sin el técnico {@code SISTEMA}, por nombre (SCR-020). */
    List<Usuario> findByRolNotOrderByNombreAscIdAsc(String rol);

    boolean existsByRolAndActivoTrue(String rol);

    boolean existsByEmailAndIdNot(String email, Long id);

    /** El usuario, con su fila bloqueada hasta el final de la transacción: para contar sus intentos sin carreras. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM Usuario u WHERE u.id = :id")
    Optional<Usuario> bloquearFila(@Param("id") long id);

    /** Como {@link #bloquearFila}, por el correo ya normalizado: para la recuperación del administrador (AP-518). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM Usuario u WHERE u.email = :email")
    Optional<Usuario> bloquearFilaPorEmail(@Param("email") String email);

    /** Da de alta una persona usuaria con su contraseña (o sin ella, en el perfil local). */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
                    INSERT INTO usuarios (email, nombre, rol, activo, clave_hash, cambiar_clave)
                    VALUES (:email, :nombre, :rol, :activo, :claveHash, :cambiarClave)
                    """, nativeQuery = true)
    int crear(
            @Param("email") String email,
            @Param("nombre") String nombre,
            @Param("rol") String rol,
            @Param("activo") boolean activo,
            @Param("claveHash") String claveHash,
            @Param("cambiarClave") boolean cambiarClave);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
                    UPDATE usuarios SET email = :email, nombre = :nombre, rol = :rol, activo = :activo
                    WHERE id = :id AND rol <> 'SISTEMA'
                    """, nativeQuery = true)
    int modificar(
            @Param("id") long id,
            @Param("email") String email,
            @Param("nombre") String nombre,
            @Param("rol") String rol,
            @Param("activo") boolean activo);

    /** Una contraseña nueva: los intentos vuelven a cero y el bloqueo se levanta. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
                    UPDATE usuarios SET clave_hash = :claveHash, cambiar_clave = :cambiarClave,
                                        intentos_fallidos = 0, bloqueado_hasta = NULL
                    WHERE id = :id AND rol <> 'SISTEMA'
                    """, nativeQuery = true)
    int fijarClave(
            @Param("id") long id, @Param("claveHash") String claveHash, @Param("cambiarClave") boolean cambiarClave);

    /** La misma contraseña con una huella más fuerte, al entrar (DEC-076 §2.3); no cambia nada más. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = "UPDATE usuarios SET clave_hash = :claveHash WHERE id = :id", nativeQuery = true)
    int renovarHuella(@Param("id") long id, @Param("claveHash") String claveHash);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
                    UPDATE usuarios SET intentos_fallidos = :intentos, bloqueado_hasta = :bloqueadoHasta
                    WHERE id = :id
                    """, nativeQuery = true)
    int fijarIntentos(
            @Param("id") long id, @Param("intentos") int intentos, @Param("bloqueadoHasta") Instant bloqueadoHasta);
}
