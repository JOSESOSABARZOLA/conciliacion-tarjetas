package com.veris.conciliacion.batch.persistencia.auditoria;

import com.veris.conciliacion.core.puertos.Reloj;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * {@code auditoria}: solo inserción (V004), con JDBC (BACKEND_COMPONENT_DESIGN §4). La consulta lee {@code v_auditoria},
 * con el liquidador de la fila auditada (V006; AP-231). La usan solo los servicios de auditoría.
 */
@Repository
public class AuditoriaRepository {

    private final JdbcClient jdbc;

    public AuditoriaRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Un evento firmado por el usuario SISTEMA, en la transacción en curso.
     *
     * @throws IllegalStateException si no hay exactamente un usuario SISTEMA (lo siembra R__catalogos.sql)
     */
    public void insertarDelSistema(String accion, String tabla, long registroId, String contextoJson) {
        int filas = jdbc.sql("""
                        INSERT INTO auditoria (usuario_id, accion, tabla, registro_id, contexto)
                        SELECT id, :accion, :tabla, :registro, CAST(:contexto AS jsonb)
                        FROM usuarios WHERE rol = 'SISTEMA'
                        """)
                .param("accion", accion)
                .param("tabla", tabla)
                .param("registro", registroId)
                .param("contexto", contextoJson)
                .update();
        if (filas != 1) {
            throw new IllegalStateException("Se esperaba un usuario SISTEMA y hay " + filas);
        }
    }

    /**
     * Un evento firmado por un usuario, que puede ser el SISTEMA, en la transacción en curso. Sin fila, también sin
     * tabla ({@code ck_aud_objeto}).
     */
    public void insertar(long usuarioId, String accion, String tabla, Long registroId, String contextoJson) {
        jdbc.sql("""
                        INSERT INTO auditoria (usuario_id, accion, tabla, registro_id, contexto)
                        VALUES (:usuario, :accion, CAST(:tabla AS TEXT), CAST(:registro AS BIGINT),
                                CAST(:contexto AS jsonb))
                        """)
                .param("usuario", usuarioId)
                .param("accion", accion)
                .param("tabla", registroId == null ? null : tabla)
                .param("registro", registroId)
                .param("contexto", contextoJson)
                .update();
    }

    /** Si ya hay un evento de esa acción sobre esa fila con ese valor en su contexto. */
    public boolean existe(String accion, String tabla, long registroId, String clave, String valor) {
        return jdbc.sql("""
                        SELECT EXISTS (SELECT 1 FROM auditoria
                                       WHERE accion = :accion AND tabla = :tabla AND registro_id = :registro
                                         AND contexto ->> :clave = :valor)
                        """)
                .param("accion", accion)
                .param("tabla", tabla)
                .param("registro", registroId)
                .param("clave", clave)
                .param("valor", valor)
                .query(Boolean.class)
                .single();
    }

    /** Un evento con el nombre de quien lo hizo y la descripción de la acción. */
    public record EventoFila(
            long id,
            OffsetDateTime createdAt,
            String usuario,
            Long bancoId,
            String accion,
            String accionDescripcion,
            String tabla,
            Long registroId) {}

    /** Un evento con lo que se guardó de él, en JSON. */
    public record DetalleFila(EventoFila evento, String antes, String despues, String contexto) {}

    /** Los filtros de la consulta; uno nulo o vacío no filtra. Las fechas son de Ecuador. */
    public record Filtros(LocalDate desde, LocalDate hasta, Long usuarioId, Long bancoId, List<String> acciones) {}

    private static final String COLUMNAS = "a.id, a.created_at, u.nombre AS usuario, a.banco_id, a.accion,"
            + " c.descripcion AS accion_descripcion, a.tabla, a.registro_id";
    private static final String ORIGEN = " FROM v_auditoria a JOIN usuarios u ON u.id = a.usuario_id"
            + " JOIN acciones_auditoria c ON c.codigo = a.accion";
    private static final String DETALLE =
            ", a.antes::text AS antes, a.despues::text AS despues, a.contexto::text AS contexto";

    public long contar(Filtros filtros) {
        Map<String, Object> parametros = new HashMap<>();
        // Sin las uniones: usuario_id y accion son claves foráneas obligatorias, así que no cambian la cuenta (AP-323)
        return jdbc.sql("SELECT count(*) FROM v_auditoria a" + donde(filtros, parametros))
                .params(parametros)
                .query(Long.class)
                .single();
    }

    /** Una acción del catálogo, con su nombre. */
    public record AccionFila(String codigo, String descripcion) {}

    /** El catálogo de acciones, por código. */
    public List<AccionFila> acciones() {
        return jdbc.sql("SELECT codigo, descripcion FROM acciones_auditoria ORDER BY codigo")
                .query((fila, n) -> new AccionFila(fila.getString("codigo"), fila.getString("descripcion")))
                .list();
    }

    /** Por fecha y hora, y por id para que el orden sea estable. */
    public List<EventoFila> pagina(Filtros filtros, boolean ascendente, long desde, int cuantos) {
        Map<String, Object> parametros = new HashMap<>();
        parametros.put("desde_fila", desde);
        parametros.put("cuantos", cuantos);
        String sentido = ascendente ? "ASC" : "DESC";
        return jdbc.sql("SELECT " + COLUMNAS + ORIGEN + donde(filtros, parametros) + " ORDER BY a.created_at " + sentido
                        + ", a.id " + sentido + " OFFSET :desde_fila LIMIT :cuantos")
                .params(parametros)
                .query((fila, n) -> evento(fila))
                .list();
    }

    public Optional<DetalleFila> detalle(long id) {
        return jdbc.sql("SELECT " + COLUMNAS + DETALLE + ORIGEN + " WHERE a.id = :id")
                .param("id", id)
                .query((fila, n) -> detalle(fila))
                .optional();
    }

    /** Como {@link #pagina}, con lo que se guardó de cada evento: para el Excel. */
    public List<DetalleFila> paginaConDetalle(Filtros filtros, boolean ascendente, long desde, int cuantos) {
        Map<String, Object> parametros = new HashMap<>();
        parametros.put("desde_fila", desde);
        parametros.put("cuantos", cuantos);
        String sentido = ascendente ? "ASC" : "DESC";
        return jdbc.sql("SELECT " + COLUMNAS + DETALLE + ORIGEN + donde(filtros, parametros) + " ORDER BY a.created_at "
                        + sentido + ", a.id " + sentido + " OFFSET :desde_fila LIMIT :cuantos")
                .params(parametros)
                .query((fila, n) -> detalle(fila))
                .list();
    }

    private static DetalleFila detalle(ResultSet fila) throws SQLException {
        return new DetalleFila(
                evento(fila), fila.getString("antes"), fila.getString("despues"), fila.getString("contexto"));
    }

    private static String donde(Filtros filtros, Map<String, Object> parametros) {
        List<String> condiciones = new ArrayList<>();
        // Los días de Ecuador como un rango de created_at, sin transformar la columna, para que use su índice (AP-323)
        if (filtros.desde() != null) {
            condiciones.add("a.created_at >= :inicio");
            parametros.put("inicio", inicioDelDia(filtros.desde()));
        }
        if (filtros.hasta() != null) {
            condiciones.add("a.created_at < :fin");
            parametros.put("fin", inicioDelDia(filtros.hasta().plusDays(1)));
        }
        if (filtros.usuarioId() != null) {
            condiciones.add("a.usuario_id = :usuario");
            parametros.put("usuario", filtros.usuarioId());
        }
        if (filtros.bancoId() != null) {
            condiciones.add("a.banco_id = :banco");
            parametros.put("banco", filtros.bancoId());
        }
        if (filtros.acciones() != null && !filtros.acciones().isEmpty()) {
            condiciones.add("a.accion IN (:acciones)");
            parametros.put("acciones", filtros.acciones());
        }
        return condiciones.isEmpty() ? "" : " WHERE " + String.join(" AND ", condiciones);
    }

    private static OffsetDateTime inicioDelDia(LocalDate dia) {
        return dia.atStartOfDay(Reloj.ZONA_NEGOCIO).toOffsetDateTime();
    }

    private static EventoFila evento(ResultSet fila) throws SQLException {
        return new EventoFila(
                fila.getLong("id"),
                fila.getObject("created_at", OffsetDateTime.class),
                fila.getString("usuario"),
                fila.getObject("banco_id", Long.class),
                fila.getString("accion"),
                fila.getString("accion_descripcion"),
                fila.getString("tabla"),
                fila.getObject("registro_id", Long.class));
    }
}
