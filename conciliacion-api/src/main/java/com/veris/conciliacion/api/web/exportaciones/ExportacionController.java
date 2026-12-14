package com.veris.conciliacion.api.web.exportaciones;

import com.veris.conciliacion.api.web.comun.ErrorDeLaApi;
import com.veris.conciliacion.api.web.comun.UsuarioAutenticado;
import com.veris.conciliacion.api.web.exportaciones.ExportacionResponses.EstadoResponse;
import com.veris.conciliacion.api.web.exportaciones.ExportacionResponses.ExportacionResponse;
import com.veris.conciliacion.api.web.exportaciones.ExportacionResponses.OpcionesResponse;
import com.veris.conciliacion.api.web.exportaciones.ExportacionResponses.VistaPreviaResponse;
import com.veris.conciliacion.batch.aplicacion.exportacion.ExportacionService;
import com.veris.conciliacion.batch.aplicacion.exportacion.ExportacionService.Descarga;
import com.veris.conciliacion.batch.aplicacion.exportacion.ExportacionService.ExportacionDelCorte;
import com.veris.conciliacion.batch.aplicacion.exportacion.ExportacionService.Generada;
import com.veris.conciliacion.batch.aplicacion.exportacion.ExportacionService.Opciones;
import com.veris.conciliacion.batch.aplicacion.exportacion.ExportacionService.Solicitud;
import com.veris.conciliacion.batch.aplicacion.exportacion.ExportacionService.VistaPrevia;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * El archivo al ERP (SCR-013; HU-043 a HU-046): opciones, vista previa, generar, la lista del corte, descargar y sus
 * transiciones según EST-07 (OPA-038 a OPA-046; AP-228).
 */
@RestController
public class ExportacionController {

    private static final MediaType CSV = new MediaType("text", "csv", StandardCharsets.UTF_8);

    private final ExportacionService exportaciones;

    public ExportacionController(ExportacionService exportaciones) {
        this.exportaciones = exportaciones;
    }

    private static final String PILOTO = "PILOTO";

    @GetMapping("/api/v1/cortes/{id}/exportacion/opciones")
    public OpcionesResponse opciones(@PathVariable("id") long corteId) {
        Opciones opciones = exportaciones.opciones(corteId);
        return new OpcionesResponse(
                opciones.plantillas().stream()
                        .map(plantilla -> new OpcionesResponse.Plantilla(
                                plantilla.plantilla(),
                                plantilla.lineas(),
                                plantilla.total().toString()))
                        .toList(),
                opciones.erroresPendientes(),
                opciones.debilesPendientes());
    }

    /** La validación previa, el control contable y las primeras líneas; no guarda nada (OPA-039). */
    @PostMapping("/api/v1/exportaciones/previsualizar")
    public VistaPreviaResponse previsualizar(@Valid @RequestBody ExportacionPrevisualizarRequest cuerpo) {
        VistaPrevia vista = exportaciones.previsualizar(new Solicitud(
                cuerpo.corteId(), cuerpo.fechaContable(), cuerpo.plantillas(), cuerpo.confirmarParcial()));
        return new VistaPreviaResponse(
                vista.validaciones().stream()
                        .map(validacion -> new VistaPreviaResponse.Validacion(
                                validacion.regla(), validacion.ok(), validacion.detalle(), List.of()))
                        .toList(),
                new VistaPreviaResponse.Control(
                        vista.control().banco().toString(),
                        vista.control().cxc().toString(),
                        vista.control().resto().toString(),
                        vista.control().diferencias().toString(),
                        vista.control().cuadra()),
                List.of(new VistaPreviaResponse.Preview(
                        vista.plantilla(),
                        vista.lineas().stream()
                                .map(linea -> new VistaPreviaResponse.Linea(linea.nroLinea(), linea.campos()))
                                .toList())));
    }

    @GetMapping("/api/v1/exportaciones")
    public List<ExportacionResponse> lista(
            @RequestParam(name = "corteId", required = false) Long corteId,
            @RequestParam(name = "bancoId", required = false) Long bancoId,
            @RequestParam(name = "estado", required = false) String estado,
            @RequestParam(name = "modo", required = false) String modo) {
        sinPiloto(modo);
        return exportaciones
                .lista(Optional.ofNullable(corteId), Optional.ofNullable(bancoId), Optional.ofNullable(estado))
                .stream()
                .map(ExportacionController::respuesta)
                .toList();
    }

    @PostMapping("/api/v1/exportaciones/{id}/depositada")
    public EstadoResponse entregada(@PathVariable("id") long id) {
        return new EstadoResponse(exportaciones.marcarEntregada(id));
    }

    @PostMapping("/api/v1/exportaciones/{id}/documento-erp")
    public EstadoResponse documento(
            @PathVariable("id") long id,
            @Valid @RequestBody ExportacionRequests.DocumentoRequest cuerpo,
            @AuthenticationPrincipal UsuarioAutenticado usuario) {
        return new EstadoResponse(exportaciones.registrarDocumento(
                id, cuerpo.numeroDocumentoErp().strip(), cuerpo.fechaImportacion(), usuario.id()));
    }

    @PostMapping("/api/v1/exportaciones/{id}/fallida")
    public EstadoResponse rechazada(
            @PathVariable("id") long id, @Valid @RequestBody ExportacionRequests.RechazoRequest cuerpo) {
        return new EstadoResponse(
                exportaciones.marcarRechazada(id, cuerpo.errorDetalle().strip()));
    }

    /** Solo si quien anula confirma que el ERP no importó el archivo (AP-228). */
    @PostMapping("/api/v1/exportaciones/{id}/anular")
    public EstadoResponse anular(
            @PathVariable("id") long id,
            @Valid @RequestBody ExportacionRequests.AnulacionRequest cuerpo,
            @AuthenticationPrincipal UsuarioAutenticado usuario) {
        if (!cuerpo.confirmaNoImportadaEnErp()) {
            throw ErrorDeLaApi.campoNoValido(
                    "confirmaNoImportadaEnErp", "confirme que el ERP no importó el archivo antes de anularlo");
        }
        return new EstadoResponse(exportaciones.anular(id, cuerpo.motivo().strip(), usuario.id()));
    }

    @PostMapping("/api/v1/exportaciones")
    @ResponseStatus(HttpStatus.CREATED)
    public ExportacionCrearResponse generar(
            @Valid @RequestBody ExportacionCrearRequest cuerpo, @AuthenticationPrincipal UsuarioAutenticado usuario) {
        sinPiloto(cuerpo.modo());
        Generada generada = exportaciones.generar(
                new Solicitud(cuerpo.corteId(), cuerpo.fechaContable(), cuerpo.plantillas(), cuerpo.confirmarParcial()),
                usuario.id());
        return new ExportacionCrearResponse(
                generada.grupoExport(),
                generada.archivos().stream()
                        .map(archivo -> new ExportacionCrearResponse.Archivo(
                                archivo.id(),
                                archivo.plantilla(),
                                archivo.nombre(),
                                archivo.totalLineas(),
                                archivo.totalValor().toString(),
                                archivo.hash(),
                                archivo.estado()))
                        .toList());
    }

    /** Los bytes exactos del archivo, tras comprobar su huella; la descarga queda auditada ({@code CSV_DESCARGADO}). */
    @GetMapping("/api/v1/exportaciones/{id}/archivo")
    public ResponseEntity<byte[]> descargar(
            @PathVariable("id") long id, @AuthenticationPrincipal UsuarioAutenticado usuario) {
        Descarga descarga = exportaciones.descargar(id, usuario.id());
        return ResponseEntity.ok()
                .contentType(CSV)
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename(descarga.nombre(), StandardCharsets.UTF_8)
                                .build()
                                .toString())
                .body(descarga.contenido());
    }

    /** El modo piloto necesita Business Central (HU-047): aún no está disponible (AP-228). */
    private static void sinPiloto(String modo) {
        if (PILOTO.equals(modo)) {
            throw ErrorDeLaApi.campoNoValido(
                    "modo", "el modo piloto aún no está disponible: necesita Business Central");
        }
    }

    private static ExportacionResponse respuesta(ExportacionDelCorte exportacion) {
        return new ExportacionResponse(
                exportacion.id(),
                exportacion.grupo(),
                exportacion.corteId(),
                exportacion.plantilla(),
                exportacion.nombre(),
                exportacion.fechaContable(),
                exportacion.totalLineas(),
                exportacion.totalValor().toString(),
                exportacion.hash(),
                exportacion.estado(),
                exportacion.generadaAt(),
                exportacion.numeroDocumentoErp().orElse(null),
                exportacion.contabilizadoAt().orElse(null),
                exportacion.errorDetalle().orElse(null));
    }
}
