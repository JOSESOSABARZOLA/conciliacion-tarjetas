package com.veris.conciliacion.batch.persistencia.catalogos;

import java.sql.Array;
import java.sql.SQLException;
import java.util.List;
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
}
