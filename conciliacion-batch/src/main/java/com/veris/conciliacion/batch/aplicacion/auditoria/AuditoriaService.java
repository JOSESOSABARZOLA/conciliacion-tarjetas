package com.veris.conciliacion.batch.aplicacion.auditoria;

import com.veris.conciliacion.batch.persistencia.auditoria.AuditoriaRepository;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * La auditoría de solo inserción (§3.11 del diseño). Por ahora, los eventos del sistema; los de las personas llegan
 * con la sesión (HU-059). Se registra siempre dentro de la transacción del cambio que audita.
 */
@Service
public class AuditoriaService {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final AuditoriaRepository auditoria;

    public AuditoriaService(AuditoriaRepository auditoria) {
        this.auditoria = auditoria;
    }

    /**
     * Un evento sin persona, firmado por el usuario SISTEMA.
     *
     * @param accion código de {@code acciones_auditoria}
     * @param tabla tabla de la fila afectada
     * @param registroId identificador de esa fila
     * @param contexto datos del evento; nunca datos personales
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void registrarDelSistema(String accion, String tabla, long registroId, Map<String, String> contexto) {
        auditoria.insertarDelSistema(accion, tabla, registroId, JSON.writeValueAsString(new TreeMap<>(contexto)));
    }
}
