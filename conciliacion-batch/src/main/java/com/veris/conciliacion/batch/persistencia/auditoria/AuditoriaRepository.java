package com.veris.conciliacion.batch.persistencia.auditoria;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** {@code auditoria}: solo inserción (V004), con JDBC (BACKEND_COMPONENT_DESIGN §4). La usa solo el servicio de auditoría. */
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
}
