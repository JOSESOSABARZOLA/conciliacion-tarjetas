package com.veris.conciliacion.batch.persistencia.corte;

import java.time.LocalDate;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** {@code cortes}. Lo usa solo el servicio del corte (R-06). */
@Repository
public class CorteRepository {

    /** Un corte con sus fechas. */
    public record CorteFila(long id, LocalDate fechaDesde, LocalDate fechaHasta) {}

    private final JdbcClient jdbc;

    public CorteRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Crea el corte si no existe; el índice único de banco e inicio evita duplicarlo (ux_corte_inicio). */
    public void crearSiNoExiste(long bancoId, LocalDate desde, LocalDate hasta) {
        jdbc.sql("""
                        INSERT INTO cortes (banco_id, fecha_desde, fecha_hasta)
                        VALUES (:banco, :desde, :hasta)
                        ON CONFLICT (banco_id, fecha_desde) DO NOTHING
                        """)
                .param("banco", bancoId)
                .param("desde", desde)
                .param("hasta", hasta)
                .update();
    }

    public Optional<CorteFila> porInicio(long bancoId, LocalDate desde) {
        return jdbc.sql(
                        "SELECT id, fecha_desde, fecha_hasta FROM cortes WHERE banco_id = :banco AND fecha_desde = :desde")
                .param("banco", bancoId)
                .param("desde", desde)
                .query((fila, n) -> new CorteFila(
                        fila.getLong("id"),
                        fila.getObject("fecha_desde", LocalDate.class),
                        fila.getObject("fecha_hasta", LocalDate.class)))
                .optional();
    }
}
