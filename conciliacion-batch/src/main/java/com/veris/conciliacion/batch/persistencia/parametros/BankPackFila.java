package com.veris.conciliacion.batch.persistencia.parametros;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import org.hibernate.annotations.ColumnTransformer;
import org.hibernate.annotations.Immutable;

/**
 * La fila espejo de un pack desplegado en {@code bank_packs}: solo se inserta, nunca se modifica (DOC-013 §3.1.1;
 * DEC-013). La verdad del pack está en Git.
 */
@Entity
@Immutable
@Table(name = "bank_packs")
public class BankPackFila {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String ambito;

    @Column(name = "banco_id")
    private Long bancoId;

    @Column(name = "pack_version", nullable = false)
    private String packVersion;

    @Column(name = "git_commit", nullable = false)
    private String gitCommit;

    @Column(name = "pack_hash", nullable = false)
    private String packHash;

    @Column(name = "schema_version", nullable = false)
    private int schemaVersion;

    // El pack compilado se escribe como JSONB; se lee como texto
    @ColumnTransformer(write = "?::jsonb")
    @Column(nullable = false, columnDefinition = "jsonb")
    private String config;

    @Column(name = "desplegado_at", insertable = false, updatable = false)
    private OffsetDateTime desplegadoAt;

    protected BankPackFila() {}

    public BankPackFila(
            String ambito,
            Long bancoId,
            String packVersion,
            String gitCommit,
            String packHash,
            int schemaVersion,
            String config) {
        this.ambito = ambito;
        this.bancoId = bancoId;
        this.packVersion = packVersion;
        this.gitCommit = gitCommit;
        this.packHash = packHash;
        this.schemaVersion = schemaVersion;
        this.config = config;
    }

    public Long getId() {
        return id;
    }

    public String getAmbito() {
        return ambito;
    }

    public Long getBancoId() {
        return bancoId;
    }

    public String getPackVersion() {
        return packVersion;
    }

    public String getGitCommit() {
        return gitCommit;
    }

    public String getPackHash() {
        return packHash;
    }

    public int getSchemaVersion() {
        return schemaVersion;
    }

    public String getConfig() {
        return config;
    }

    public OffsetDateTime getDesplegadoAt() {
        return desplegadoAt;
    }
}
