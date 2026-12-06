package com.veris.conciliacion.api.web.exportaciones;

import com.veris.conciliacion.api.web.comun.DescargaDeExcel;
import com.veris.conciliacion.api.web.comun.ErrorDeLaApi;
import com.veris.conciliacion.api.web.comun.UsuarioAutenticado;
import com.veris.conciliacion.batch.aplicacion.exportacion.ReporteBancoService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

/**
 * El reporte de un corte para su liquidador (SCR-006; OPA-083; AP-276): solo datos de sus propios archivos, generado al
 * momento y auditado. Solo lo descargan los roles que operan (D-T2), por la configuración de seguridad.
 */
@RestController
public class ReporteBancoController {

    private final ReporteBancoService reportes;

    public ReporteBancoController(ReporteBancoService reportes) {
        this.reportes = reportes;
    }

    @GetMapping("/api/v1/cortes/{id}/reporte-banco.xlsx")
    public ResponseEntity<StreamingResponseBody> reporte(
            @PathVariable("id") long corteId, @AuthenticationPrincipal UsuarioAutenticado usuario) {
        ReporteBancoService.Descarga descarga = reportes.generar(corteId, usuario.id())
                .orElseThrow(() -> ErrorDeLaApi.noEncontrado("No existe el corte " + corteId));
        return DescargaDeExcel.de(descarga.nombre(), salida -> salida.write(descarga.contenido()));
    }
}
