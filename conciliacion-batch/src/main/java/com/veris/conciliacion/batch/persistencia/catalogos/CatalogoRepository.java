package com.veris.conciliacion.batch.persistencia.catalogos;

import java.sql.Array;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Lectura de los catálogos que mantienen las semillas ({@code R__catalogos.sql}). Lo usa solo el servicio de catálogos (R-06). */
@Repository
public class CatalogoRepository {

    /** Un banco activo del catálogo. */
    public record BancoFila(
            long id, String codigo, String nombre, boolean esAdquirente, boolean esReceptor, List<String> marcas) {}

    /** Un motivo de error del catálogo. */
    public record MotivoFila(String codigo, String nombre) {}

    private final JdbcClient jdbc;

    public CatalogoRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<BancoFila> bancosActivos() {
        return jdbc.sql("""
                        SELECT id, codigo, nombre, es_adquirente, es_receptor, marcas
                        FROM bancos WHERE activo ORDER BY nombre
                        """)
                .query((fila, n) -> new BancoFila(
                        fila.getLong("id"),
                        fila.getString("codigo"),
                        fila.getString("nombre"),
                        fila.getBoolean("es_adquirente"),
                        fila.getBoolean("es_receptor"),
                        marcas(fila.getArray("marcas"))))
                .list();
    }

    public List<MotivoFila> motivosDeError() {
        return jdbc.sql("SELECT codigo, nombre FROM motivos_error ORDER BY codigo")
                .query((fila, n) -> new MotivoFila(fila.getString("codigo"), fila.getString("nombre")))
                .list();
    }

    private static List<String> marcas(Array arreglo) throws SQLException {
        return arreglo == null ? List.of() : List.of((String[]) arreglo.getArray());
    }

    /** La cuenta principal y activa de un banco receptor, si la tiene. */
    public Optional<Long> cuentaPrincipal(long bancoId) {
        return jdbc.sql("""
                        SELECT id FROM cuentas_bancarias WHERE banco_id = :banco AND es_principal AND activo
                        ORDER BY id LIMIT 1
                        """).param("banco", bancoId).query(Long.class).optional();
    }

    /** Da de alta una cuenta del banco, o la deja como está si ya existe; devuelve su id. */
    public long asegurarCuenta(long bancoId, String numero, String descripcion) {
        return jdbc.sql("""
                        INSERT INTO cuentas_bancarias (banco_id, numero_cuenta, descripcion)
                        VALUES (:banco, :numero, :descripcion)
                        ON CONFLICT (banco_id, numero_cuenta) DO UPDATE SET descripcion = EXCLUDED.descripcion
                        RETURNING id
                        """)
                .param("banco", bancoId)
                .param("numero", numero)
                .param("descripcion", descripcion)
                .query(Long.class)
                .single();
    }
}
