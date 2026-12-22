package com.veris.conciliacion.batch.persistencia.usuarios;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.Immutable;

/**
 * Un usuario, solo para leer. Las altas y los cambios van por las sentencias de {@link UsuarioRepository}: los hace
 * {@code UsuarioService}, el dueño de la tabla.
 */
@Entity
@Immutable
@Table(name = "usuarios")
public class Usuario {

    @Id
    private Long id;

    private String email;
    private String nombre;
    private String rol;
    private boolean activo;

    /** La huella de la contraseña con el prefijo de su algoritmo (DEC-076); nula en el perfil local. */
    private String claveHash;

    private boolean cambiarClave;
    private int intentosFallidos;
    private Instant bloqueadoHasta;

    protected Usuario() {}

    public Long getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getNombre() {
        return nombre;
    }

    public String getRol() {
        return rol;
    }

    public boolean isActivo() {
        return activo;
    }

    public String getClaveHash() {
        return claveHash;
    }

    public boolean isCambiarClave() {
        return cambiarClave;
    }

    public int getIntentosFallidos() {
        return intentosFallidos;
    }

    public Instant getBloqueadoHasta() {
        return bloqueadoHasta;
    }
}
