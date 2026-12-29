package com.veris.conciliacion.api.web.auditoria;

import com.veris.conciliacion.api.web.comun.DescargaDeExcel;
import com.veris.conciliacion.api.web.comun.ErrorDeLaApi;
import com.veris.conciliacion.api.web.errores.PaginaResponse;
import com.veris.conciliacion.batch.aplicacion.auditoria.AuditoriaQueryService;
import com.veris.conciliacion.batch.aplicacion.auditoria.AuditoriaQueryService.DetalleDeEvento;
import com.veris.conciliacion.batch.aplicacion.auditoria.AuditoriaQueryService.EventoDeAuditoria;
import com.veris.conciliacion.batch.aplicacion.auditoria.AuditoriaQueryService.FiltrosDeAuditoria;
import com.veris.conciliacion.batch.aplicacion.auditoria.AuditoriaQueryService.PaginaDeEventos;
import com.veris.conciliacion.batch.aplicacion.catalogos.CatalogoQueryService;
import com.veris.conciliacion.batch.aplicacion.catalogos.CatalogoQueryService.BancoDelCatalogo;
import com.veris.conciliacion.batch.excel.LibroDeSalida;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

/**
 * La auditoría (SCR-017; HU-059, HU-040): los eventos, su detalle y su Excel (OPA-056 a OPA-058; AP-231) y las acciones (OPA-095). Solo para la
 * contadora, el auditor y el administrador.
 */
@RestController
public class AuditoriaController {

    private static final int TAMANO_MAXIMO = 500;
    private static final String MAS_RECIENTE = "createdAt,desc";
    private static final String MAS_ANTIGUO = "createdAt,asc";
    private static final List<String> COLUMNAS =
            List.of("Fecha y hora", "Usuario", "Liquidador", "Evento", "Código", "Objeto", "Registro", "Contexto");

    private final AuditoriaQueryService auditoria;
    private final CatalogoQueryService catalogos;

    public AuditoriaController(AuditoriaQueryService auditoria, CatalogoQueryService catalogos) {
        this.auditoria = auditoria;
        this.catalogos = catalogos;
    }

    @GetMapping("/api/v1/auditoria")
    public PaginaResponse<EventoDeAuditoriaResponse> buscar(
            @RequestParam(name = "desde", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate desde,
            @RequestParam(name = "hasta", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate hasta,
            @RequestParam(name = "usuarioId", required = false) Long usuarioId,
            @RequestParam(name = "bancoId", required = false) Long bancoId,
            @RequestParam(name = "accion", required = false) List<String> acciones,
            @RequestParam(name = "page", defaultValue = "0") int pagina,
            @RequestParam(name = "size", defaultValue = "50") int tamano,
            @RequestParam(name = "sort", defaultValue = MAS_RECIENTE) String orden) {
        if (tamano > TAMANO_MAXIMO) {
            throw new ErrorDeLaApi(400, "PAGINA_DEMASIADO_GRANDE", "Una página tiene como máximo " + TAMANO_MAXIMO);
        }
        if (pagina < 0 || tamano < 1) {
            throw ErrorDeLaApi.campoNoValido(pagina < 0 ? "page" : "size", "debe ser positivo");
        }
        PaginaDeEventos resultado = auditoria.buscar(
                filtros(desde, hasta, usuarioId, bancoId, acciones), ascendente(orden), pagina, tamano);
        return new PaginaResponse<>(
                resultado.contenido().stream()
                        .map(AuditoriaController::respuesta)
                        .toList(),
                resultado.pagina(),
                resultado.tamano(),
                resultado.totalElementos(),
                resultado.totalPaginas());
    }

    @GetMapping("/api/v1/auditoria/{id}")
    public DetalleDeEventoResponse detalle(@PathVariable("id") long id) {
        DetalleDeEvento detalle = auditoria
                .detalle(id)
                .orElseThrow(() -> ErrorDeLaApi.noEncontrado("No existe el evento de auditoría " + id));
        EventoDeAuditoria evento = detalle.evento();
        return new DetalleDeEventoResponse(
                evento.id(),
                evento.createdAt(),
                evento.usuario(),
                evento.bancoId(),
                evento.accion(),
                evento.accionDescripcion(),
                evento.tabla(),
                evento.registroId(),
                detalle.antes().orElse(null),
                detalle.despues().orElse(null),
                detalle.contexto());
    }

    /** Las acciones para elegir en el filtro (OPA-095; AP-536). */
    @GetMapping("/api/v1/auditoria/acciones")
    public AccionesDeAuditoriaResponse acciones() {
        return new AccionesDeAuditoriaResponse(auditoria.acciones().stream()
                .map(accion -> new AccionesDeAuditoriaResponse.Accion(accion.codigo(), accion.descripcion()))
                .toList());
    }

    @GetMapping("/api/v1/auditoria/export.xlsx")
    public ResponseEntity<StreamingResponseBody> exportar(
            @RequestParam(name = "desde", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate desde,
            @RequestParam(name = "hasta", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate hasta,
            @RequestParam(name = "usuarioId", required = false) Long usuarioId,
            @RequestParam(name = "bancoId", required = false) Long bancoId,
            @RequestParam(name = "accion", required = false) List<String> acciones,
            @RequestParam(name = "sort", defaultValue = MAS_RECIENTE) String orden) {
        List<DetalleDeEvento> eventos =
                auditoria.paraExcel(filtros(desde, hasta, usuarioId, bancoId, acciones), ascendente(orden));
        Map<Long, String> bancos =
                catalogos.bancos().stream().collect(Collectors.toMap(BancoDelCatalogo::id, BancoDelCatalogo::nombre));
        List<List<String>> filas = eventos.stream()
                .map(detalle -> {
                    EventoDeAuditoria evento = detalle.evento();
                    return Arrays.asList(
                            evento.createdAt().toString(),
                            evento.usuario(),
                            evento.bancoId() == null ? null : bancos.get(evento.bancoId()),
                            evento.accionDescripcion(),
                            evento.accion(),
                            evento.tabla(),
                            evento.registroId() == null
                                    ? null
                                    : evento.registroId().toString(),
                            detalle.contexto().isEmpty()
                                    ? null
                                    : detalle.contexto().toString());
                })
                .toList();
        List<LibroDeSalida.Hoja> libro = List.of(new LibroDeSalida.Hoja("Auditoría", COLUMNAS, filas));
        return DescargaDeExcel.de("auditoria.xlsx", salida -> LibroDeSalida.escribir(libro, salida));
    }

    private static FiltrosDeAuditoria filtros(
            LocalDate desde, LocalDate hasta, Long usuarioId, Long bancoId, List<String> acciones) {
        if (desde != null && hasta != null && desde.isAfter(hasta)) {
            throw ErrorDeLaApi.campoNoValido("desde", "no puede ser posterior a hasta");
        }
        List<String> limpias = acciones == null
                ? List.of()
                : acciones.stream()
                        .map(String::strip)
                        .filter(accion -> !accion.isEmpty())
                        .toList();
        return new FiltrosDeAuditoria(desde, hasta, usuarioId, bancoId, limpias);
    }

    private static boolean ascendente(String orden) {
        if (MAS_RECIENTE.equals(orden)) {
            return false;
        }
        if (MAS_ANTIGUO.equals(orden)) {
            return true;
        }
        throw new ErrorDeLaApi(
                400, "ORDEN_NO_PERMITIDO", "La auditoría se ordena solo por fecha: createdAt,desc o createdAt,asc");
    }

    private static EventoDeAuditoriaResponse respuesta(EventoDeAuditoria evento) {
        return new EventoDeAuditoriaResponse(
                evento.id(),
                evento.createdAt(),
                evento.usuario(),
                evento.bancoId(),
                evento.accion(),
                evento.accionDescripcion(),
                evento.tabla(),
                evento.registroId());
    }
}
