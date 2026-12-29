package com.veris.conciliacion.batch.aplicacion.auditoria;

import com.veris.conciliacion.batch.persistencia.auditoria.AuditoriaRepository;
import com.veris.conciliacion.batch.persistencia.auditoria.AuditoriaRepository.DetalleFila;
import com.veris.conciliacion.batch.persistencia.auditoria.AuditoriaRepository.EventoFila;
import com.veris.conciliacion.batch.persistencia.auditoria.AuditoriaRepository.Filtros;
import java.text.Collator;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * La consulta de la auditoría (SCR-017; HU-059; AP-231): quién hizo qué y cuándo, con el liquidador de la fila auditada.
 * Solo lee; la auditoría es de solo inserción.
 */
@Service
public class AuditoriaQueryService {

    /** Cuántas filas lleva como máximo el Excel de la auditoría. */
    public static final int FILAS_DEL_EXCEL = 100_000;

    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** Un evento: quién, qué, cuándo y sobre qué fila, con el liquidador de esa fila si tiene. */
    public record EventoDeAuditoria(
            long id,
            OffsetDateTime createdAt,
            String usuario,
            Long bancoId,
            String accion,
            String accionDescripcion,
            String tabla,
            Long registroId) {}

    /** Los filtros de la consulta; uno nulo o vacío no filtra. Las fechas son de Ecuador. */
    public record FiltrosDeAuditoria(
            LocalDate desde, LocalDate hasta, Long usuarioId, Long bancoId, List<String> acciones) {

        Filtros paraLaVista() {
            return new Filtros(desde, hasta, usuarioId, bancoId, acciones);
        }
    }

    /** Un evento con lo que se guardó: {@code antes} y {@code despues} son JSON o vacíos; el contexto, textos. */
    public record DetalleDeEvento(
            EventoDeAuditoria evento,
            Optional<JsonNode> antes,
            Optional<JsonNode> despues,
            Map<String, String> contexto) {}

    public record PaginaDeEventos(
            List<EventoDeAuditoria> contenido, int pagina, int tamano, long totalElementos, int totalPaginas) {}

    private final AuditoriaRepository auditoria;

    public AuditoriaQueryService(AuditoriaRepository auditoria) {
        this.auditoria = auditoria;
    }

    /**
     * Si ya se registró esa acción sobre esa fila con ese valor en su contexto: lo que hace de un solo uso una
     * solicitud de TI (AP-518).
     */
    @Transactional(readOnly = true)
    public boolean yaRegistrado(String accion, String tabla, long registroId, String clave, String valor) {
        return auditoria.existe(accion, tabla, registroId, clave, valor);
    }

    /** Una acción que se audita, con su nombre. */
    public record AccionDeAuditoria(String codigo, String descripcion) {}

    /** Las acciones del catálogo, por el orden alfabético español de su nombre (AP-536). */
    @Transactional(readOnly = true)
    public List<AccionDeAuditoria> acciones() {
        Collator alfabetico = Collator.getInstance(Locale.of("es"));
        return auditoria.acciones().stream()
                .map(fila -> new AccionDeAuditoria(fila.codigo(), fila.descripcion()))
                .sorted(Comparator.comparing(AccionDeAuditoria::descripcion, alfabetico))
                .toList();
    }

    @Transactional(readOnly = true)
    public PaginaDeEventos buscar(FiltrosDeAuditoria filtros, boolean ascendente, int pagina, int tamano) {
        long total = auditoria.contar(filtros.paraLaVista());
        return new PaginaDeEventos(
                auditoria.pagina(filtros.paraLaVista(), ascendente, (long) pagina * tamano, tamano).stream()
                        .map(AuditoriaQueryService::evento)
                        .toList(),
                pagina,
                tamano,
                total,
                (int) ((total + tamano - 1) / tamano));
    }

    /** Lo mismo que la búsqueda, sin paginar, hasta {@value #FILAS_DEL_EXCEL} filas, con su contexto. */
    @Transactional(readOnly = true)
    public List<DetalleDeEvento> paraExcel(FiltrosDeAuditoria filtros, boolean ascendente) {
        return auditoria.paginaConDetalle(filtros.paraLaVista(), ascendente, 0, FILAS_DEL_EXCEL).stream()
                .map(AuditoriaQueryService::detalle)
                .toList();
    }

    @Transactional(readOnly = true)
    public Optional<DetalleDeEvento> detalle(long id) {
        return auditoria.detalle(id).map(AuditoriaQueryService::detalle);
    }

    private static DetalleDeEvento detalle(DetalleFila fila) {
        Map<String, String> contexto = new LinkedHashMap<>();
        Optional.ofNullable(fila.contexto())
                .map(JSON::readTree)
                .ifPresent(arbol -> arbol.properties()
                        .forEach(campo -> contexto.put(
                                campo.getKey(),
                                campo.getValue().isString()
                                        ? campo.getValue().stringValue()
                                        : campo.getValue().toString())));
        return new DetalleDeEvento(
                evento(fila.evento()),
                Optional.ofNullable(fila.antes()).map(JSON::readTree),
                Optional.ofNullable(fila.despues()).map(JSON::readTree),
                contexto);
    }

    private static EventoDeAuditoria evento(EventoFila fila) {
        return new EventoDeAuditoria(
                fila.id(),
                fila.createdAt(),
                fila.usuario(),
                fila.bancoId(),
                fila.accion(),
                fila.accionDescripcion(),
                fila.tabla(),
                fila.registroId());
    }
}
