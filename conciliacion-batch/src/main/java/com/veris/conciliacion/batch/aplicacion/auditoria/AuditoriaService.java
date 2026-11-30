package com.veris.conciliacion.batch.aplicacion.auditoria;

import com.veris.conciliacion.batch.persistencia.auditoria.AuditoriaRepository;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * La auditoría de solo inserción (§3.11 del diseño), siempre dentro de la transacción del cambio que audita. El
 * contexto nunca lleva datos personales.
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
        auditoria.insertarDelSistema(accion, tabla, registroId, json(contexto));
    }

    /**
     * Un evento firmado por un usuario, que puede ser el SISTEMA, sobre una fila; sin fila si {@code registroId} es
     * nulo, como un archivo demasiado grande que no llegó a registrarse.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void registrar(long usuarioId, String accion, String tabla, Long registroId, Map<String, String> contexto) {
        auditoria.insertar(usuarioId, accion, tabla, registroId, json(contexto));
    }

    private static String json(Map<String, String> contexto) {
        return JSON.writeValueAsString(new TreeMap<>(contexto));
    }
}
