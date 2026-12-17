package com.veris.conciliacion.api.web.exportaciones;

import com.veris.conciliacion.api.web.comun.DescargaDeExcel;
import com.veris.conciliacion.api.web.comun.UsuarioAutenticado;
import com.veris.conciliacion.batch.aplicacion.exportacion.PlantillaService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

/**
 * La plantilla de un corte (SCR-011; OPA-090; AP-403): la que hoy la analista prepara a mano, generada al momento y
 * auditada. La descargan solo los roles que operan, por la configuración de seguridad.
 */
@RestController
public class PlantillaController {

    private final PlantillaService plantillas;

    public PlantillaController(PlantillaService plantillas) {
        this.plantillas = plantillas;
    }

    @GetMapping("/api/v1/cortes/{id}/plantilla.xlsx")
    public ResponseEntity<StreamingResponseBody> plantilla(
            @PathVariable("id") long corteId, @AuthenticationPrincipal UsuarioAutenticado usuario) {
        PlantillaService.Descarga descarga = plantillas.generar(corteId, usuario.id());
        return DescargaDeExcel.de(descarga.nombre(), salida -> salida.write(descarga.contenido()));
    }
}
