package com.veris.conciliacion.batch.ingestion;

import com.veris.conciliacion.batch.aplicacion.ingesta.EntradaArchivo;
import com.veris.conciliacion.batch.aplicacion.ingesta.EstadoArchivo;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaService;
import com.veris.conciliacion.batch.aplicacion.ingesta.OrigenArchivo;
import com.veris.conciliacion.batch.aplicacion.ingesta.ResultadoRecepcion;
import com.veris.conciliacion.batch.aplicacion.ingesta.TipoInsumo;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import com.veris.conciliacion.batch.ingestion.CanalRecepcion.ArchivoDisponible;
import java.io.IOException;
import java.io.InputStream;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * La recepción automática (FLN-01; HU-001): revisa el canal, entrega cada archivo nuevo a la ingesta como el usuario
 * SISTEMA con origen {@code SFTP} y lo valida. Lo validado espera su corrida, que lo normaliza (AP-191, decisión 1). No
 * escribe nada propio y no toca el origen.
 *
 * <p>Lo ya entregado se recuerda en memoria por banco, nombre, tamaño y fecha de modificación, para no volver a leerlo
 * en cada revisión (CA-001-02). Tras un reinicio se vuelve a entregar y la ingesta lo reconoce por su huella como
 * repetido (CA-002-03): no se procesa otra vez.
 */
@Service
public class RecepcionSftpService {

    /** Cuántos archivos acabaron de cada manera en una revisión. */
    public enum Desenlace {
        VALIDADO,
        RECHAZADO,
        REPETIDO,
        DEMASIADO_GRANDE,
        NO_RECIBIDO,
        NO_GUARDADO
    }

    private static final Logger LOG = LoggerFactory.getLogger(RecepcionSftpService.class);

    private final CanalRecepcion canal;
    private final IngestaService ingesta;
    private final UsuarioQueryService usuarios;
    private final Set<ArchivoDisponible> entregados = ConcurrentHashMap.newKeySet();

    public RecepcionSftpService(CanalRecepcion canal, IngestaService ingesta, UsuarioQueryService usuarios) {
        this.canal = canal;
        this.ingesta = ingesta;
        this.usuarios = usuarios;
    }

    /**
     * Una revisión del canal. Un archivo que no se pudo guardar se reintenta en la siguiente (CA-002-04).
     *
     * @return cuántos archivos acabaron de cada manera
     * @throws CanalRecepcion.CanalNoDisponible si el canal no responde (CA-001-05)
     */
    public Map<Desenlace, Integer> revisar() {
        Map<Desenlace, Integer> resumen = new EnumMap<>(Desenlace.class);
        long sistema = usuarios.idDelSistema();
        for (ArchivoDisponible archivo : canal.listar()) {
            if (entregados.contains(archivo)) {
                continue;
            }
            Desenlace desenlace = entregar(archivo, sistema);
            if (desenlace != Desenlace.NO_GUARDADO) {
                entregados.add(archivo);
            }
            resumen.merge(desenlace, 1, Integer::sum);
        }
        if (!resumen.isEmpty()) {
            LOG.info("Recepción por {}: {}", canal.nombre(), resumen);
        }
        return resumen;
    }

    private Desenlace entregar(ArchivoDisponible archivo, long sistema) {
        ResultadoRecepcion resultado;
        try (InputStream contenido = canal.abrir(archivo)) {
            resultado = ingesta.recibir(new EntradaArchivo(
                    archivo.nombre(),
                    OrigenArchivo.SFTP,
                    TipoInsumo.LIQUIDACION,
                    archivo.bancoCodigo(),
                    sistema,
                    contenido));
        } catch (IOException e) {
            // Solo la clase del error: su mensaje lleva la ruta, con el nombre original del archivo (RLG-06)
            LOG.error(
                    "ALERTA: no se pudo leer un archivo de {} ({}); se reintenta en la siguiente revisión",
                    canal.nombre(),
                    e.getClass().getSimpleName());
            return Desenlace.NO_GUARDADO;
        }
        return switch (resultado) {
            case ResultadoRecepcion.Recibido recibido ->
                ingesta.validar(recibido.archivoId()) == EstadoArchivo.VALIDADO
                        ? Desenlace.VALIDADO
                        : Desenlace.RECHAZADO;
            case ResultadoRecepcion.Duplicado duplicado -> Desenlace.REPETIDO;
            case ResultadoRecepcion.DemasiadoGrande grande -> Desenlace.DEMASIADO_GRANDE;
            case ResultadoRecepcion.NoGuardado noGuardado -> Desenlace.NO_GUARDADO;
            case ResultadoRecepcion.NoRecibido noRecibido -> {
                LOG.warn("Un archivo de {} no se recibió: {}", canal.nombre(), noRecibido.motivo());
                yield Desenlace.NO_RECIBIDO;
            }
        };
    }
}
