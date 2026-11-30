package com.veris.conciliacion.api.web.exportaciones;

import com.veris.conciliacion.api.web.comun.UsuarioAutenticado;
import com.veris.conciliacion.batch.aplicacion.exportacion.ExportacionService;
import com.veris.conciliacion.batch.aplicacion.exportacion.ExportacionService.Descarga;
import com.veris.conciliacion.batch.aplicacion.exportacion.ExportacionService.Generada;
import com.veris.conciliacion.batch.aplicacion.exportacion.ExportacionService.Solicitud;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** El archivo de cuentas por cobrar para el ERP: generarlo y descargarlo (OPA-040, OPA-041; HU-043). */
@RestController
public class ExportacionController {

    private static final MediaType CSV = new MediaType("text", "csv", StandardCharsets.UTF_8);

    private final ExportacionService exportaciones;

    public ExportacionController(ExportacionService exportaciones) {
        this.exportaciones = exportaciones;
    }

    @PostMapping("/api/v1/exportaciones")
    @ResponseStatus(HttpStatus.CREATED)
    public ExportacionCrearResponse generar(
            @Valid @RequestBody ExportacionCrearRequest cuerpo, @AuthenticationPrincipal UsuarioAutenticado usuario) {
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
}
