package com.veris.conciliacion.api.web.exportaciones;

import com.veris.conciliacion.api.web.comun.DescargaDeExcel;
import com.veris.conciliacion.api.web.comun.UsuarioAutenticado;
import com.veris.conciliacion.batch.aplicacion.exportacion.ArchivosDeRechazadosService;
import com.veris.conciliacion.batch.aplicacion.exportacion.ArchivosDeRechazadosService.Descarga;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

/**
 * Los archivos con lo que no se concilió con las cuentas por cobrar (SCR-006; OPA-088, OPA-089; AP-401) y con las que sí
 * (OPA-091; AP-492), generados al momento y auditados. Los de AX llevan textos con datos personales: los tres los
 * descargan solo los roles que operan, por la configuración de seguridad.
 */
@RestController
public class ArchivosDeRechazadosController {

    private final ArchivosDeRechazadosService archivos;

    public ArchivosDeRechazadosController(ArchivosDeRechazadosService archivos) {
        this.archivos = archivos;
    }

    @GetMapping("/api/v1/cortes/{id}/rechazados-banco.xlsx")
    public ResponseEntity<StreamingResponseBody> rechazadosDelBanco(
            @PathVariable("id") long corteId, @AuthenticationPrincipal UsuarioAutenticado usuario) {
        return respuesta(archivos.rechazadosDelBanco(corteId, usuario.id()));
    }

    @GetMapping("/api/v1/cortes/{id}/pendientes-ax.xlsx")
    public ResponseEntity<StreamingResponseBody> pendientesDeAx(
            @PathVariable("id") long corteId, @AuthenticationPrincipal UsuarioAutenticado usuario) {
        return respuesta(archivos.pendientesDeAx(corteId, usuario.id()));
    }

    @GetMapping("/api/v1/cortes/{id}/procesados-ax.xlsx")
    public ResponseEntity<StreamingResponseBody> procesadosDeAx(
            @PathVariable("id") long corteId, @AuthenticationPrincipal UsuarioAutenticado usuario) {
        return respuesta(archivos.procesadosDeAx(corteId, usuario.id()));
    }

    private static ResponseEntity<StreamingResponseBody> respuesta(Descarga descarga) {
        return DescargaDeExcel.de(descarga.nombre(), salida -> salida.write(descarga.contenido()));
    }
}
