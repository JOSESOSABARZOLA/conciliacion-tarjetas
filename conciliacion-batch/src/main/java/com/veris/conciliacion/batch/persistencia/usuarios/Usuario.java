package com.veris.conciliacion.batch.persistencia.usuarios;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

/** Un usuario, solo para leer su identidad. Su alta y su modificación llegan con la sesión (pieza 8). */
@Entity
@Immutable
@Table(name = "usuarios")
public class Usuario {

    @Id
    private Long id;

    private String rol;

    protected Usuario() {}

    public Long getId() {
        return id;
    }

    public String getRol() {
        return rol;
    }
}
