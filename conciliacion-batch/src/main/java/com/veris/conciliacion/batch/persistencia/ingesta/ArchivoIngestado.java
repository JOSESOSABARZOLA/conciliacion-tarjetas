package com.veris.conciliacion.batch.persistencia.ingesta;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import org.hibernate.annotations.ColumnTransformer;

/**
 * Un archivo ingresado ({@code archivos_ingestados}). El estado, el tipo y el origen son los textos del modelo; la
 * máquina de estados EST-01 la aplica el servicio de ingesta. La versión de fila la incrementa JPA y el trigger de V002
 * calcula el mismo valor.
 */
@Entity
@Table(name = "archivos_ingestados")
public class ArchivoIngestado {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "banco_id")
    private Long bancoId;

    @Column(name = "bank_pack_id")
    private Long bankPackId;

    @Column(nullable = false)
    private String tipo;

    @Column(nullable = false)
    private String origen;

    @Column(name = "nombre_original", nullable = false)
    private String nombreOriginal;

    @Column(name = "ruta_almacen", nullable = false)
    private String rutaAlmacen;

    @Column(name = "hash_sha256", nullable = false)
    private String hashSha256;

    @Column(name = "tamano_bytes", nullable = false)
    private long tamanoBytes;

    @Column(name = "archivo_padre_id")
    private Long archivoPadreId;

    @Column(nullable = false)
    private String estado;

    @Column(name = "error_detalle")
    private String errorDetalle;

    @Column(name = "total_registros")
    private Integer totalRegistros;

    @Column(name = "total_monto", precision = 14, scale = 2)
    private BigDecimal totalMonto;

    @ColumnTransformer(write = "?::jsonb")
    @Column(columnDefinition = "jsonb")
    private String metadatos;

    @Column(name = "recibido_at", insertable = false, updatable = false)
    private OffsetDateTime recibidoAt;

    @Column(name = "procesado_at")
    private OffsetDateTime procesadoAt;

    @Column(name = "created_by", nullable = false, updatable = false)
    private long createdBy;

    @Version
    @Column(name = "version_fila", nullable = false)
    private int versionFila;

    protected ArchivoIngestado() {}

    /**
     * @param copia dónde quedó la copia y cómo es
     * @param procedencia de qué banco, qué tipo, por dónde llegó y quién lo entregó
     */
    public ArchivoIngestado(Copia copia, Procedencia procedencia, String estado) {
        this.rutaAlmacen = copia.rutaAlmacen();
        this.hashSha256 = copia.hashSha256();
        this.tamanoBytes = copia.tamanoBytes();
        this.nombreOriginal = copia.nombreOriginal();
        this.archivoPadreId = copia.archivoPadreId();
        this.bancoId = procedencia.bancoId();
        this.tipo = procedencia.tipo();
        this.origen = procedencia.origen();
        this.createdBy = procedencia.createdBy();
        this.estado = estado;
    }

    /** La copia en el almacén; {@code archivoPadreId}, el ZIP del que salió, si salió de uno. */
    public record Copia(
            String nombreOriginal, String rutaAlmacen, String hashSha256, long tamanoBytes, Long archivoPadreId) {}

    /** {@code bancoId} vacío en los insumos del pack común. */
    public record Procedencia(Long bancoId, String tipo, String origen, long createdBy) {}

    public void cambiarEstado(String estado) {
        this.estado = estado;
    }

    /** El pack que lo interpreta (DEC-058 p. 4). */
    public void sellarConPack(long bankPackId) {
        this.bankPackId = bankPackId;
    }

    /** Qué pasó, por qué y qué hacer, si se rechazó (REH-13). */
    public void anotarError(String errorDetalle) {
        this.errorDetalle = errorDetalle;
    }

    /**
     * Lo que dejó la normalización: los vouchers útiles tras las exclusiones, base de la ecuación de control, y su
     * importe total.
     */
    public void anotarNormalizacion(int totalRegistros, BigDecimal totalMonto) {
        this.totalRegistros = totalRegistros;
        this.totalMonto = totalMonto;
    }

    /** Lo que se sabe de su contenido, en JSON, como los archivos que trae un ZIP. */
    public void anotarMetadatos(String metadatos) {
        this.metadatos = metadatos;
    }

    /** Cuándo terminó de procesarse (TRX-12). */
    public void anotarProcesado(OffsetDateTime procesadoAt) {
        this.procesadoAt = procesadoAt;
    }

    public Procedencia procedencia() {
        return new Procedencia(bancoId, tipo, origen, createdBy);
    }

    public Long getId() {
        return id;
    }

    public Long getBancoId() {
        return bancoId;
    }

    public Long getBankPackId() {
        return bankPackId;
    }

    public String getTipo() {
        return tipo;
    }

    public String getOrigen() {
        return origen;
    }

    public String getNombreOriginal() {
        return nombreOriginal;
    }

    public String getRutaAlmacen() {
        return rutaAlmacen;
    }

    public String getHashSha256() {
        return hashSha256;
    }

    public long getTamanoBytes() {
        return tamanoBytes;
    }

    public Long getArchivoPadreId() {
        return archivoPadreId;
    }

    public String getEstado() {
        return estado;
    }

    public String getErrorDetalle() {
        return errorDetalle;
    }

    public Integer getTotalRegistros() {
        return totalRegistros;
    }

    public BigDecimal getTotalMonto() {
        return totalMonto;
    }

    public String getMetadatos() {
        return metadatos;
    }

    public OffsetDateTime getProcesadoAt() {
        return procesadoAt;
    }

    public OffsetDateTime getRecibidoAt() {
        return recibidoAt;
    }

    public long getCreatedBy() {
        return createdBy;
    }
}
