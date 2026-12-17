package com.veris.conciliacion.batch.persistencia.catalogos;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

/** Un banco del catálogo, solo para leer: lo mantienen las semillas (R__catalogos.sql). */
@Entity
@Immutable
@Table(name = "bancos")
public class Banco {

    @Id
    private Long id;

    private String codigo;

    private String nombre;

    protected Banco() {}

    public Long getId() {
        return id;
    }

    public String getCodigo() {
        return codigo;
    }

    public String getNombre() {
        return nombre;
    }
}
