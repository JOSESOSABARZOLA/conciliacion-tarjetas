package com.veris.conciliacion.batch.persistencia.usuarios;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

/** Un usuario, solo para leer su identidad. Las altas van por {@link UsuarioRepository#crearSiNoExiste}. */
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
}
