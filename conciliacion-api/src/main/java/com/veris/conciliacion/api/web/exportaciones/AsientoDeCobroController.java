package com.veris.conciliacion.api.web.exportaciones;

import com.veris.conciliacion.api.web.comun.DescargaDeExcel;
import com.veris.conciliacion.api.web.comun.UsuarioAutenticado;
import com.veris.conciliacion.batch.aplicacion.exportacion.AsientoDeCobroService;
import com.veris.conciliacion.batch.aplicacion.exportacion.AsientoDeCobroService.Descarga;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

/** El asiento de cobro del corte (SCR-006; OPA-092; AP-494), solo para los roles que operan. */
@RestController
public class AsientoDeCobroController {

    private final AsientoDeCobroService asientos;

    public AsientoDeCobroController(AsientoDeCobroService asientos) {
        this.asientos = asientos;
    }

    @GetMapping("/api/v1/cortes/{id}/asiento-cobro.xlsx")
    public ResponseEntity<StreamingResponseBody> asientoDeCobro(
            @PathVariable("id") long corteId, @AuthenticationPrincipal UsuarioAutenticado usuario) {
        Descarga descarga = asientos.generar(corteId, usuario.id());
        return DescargaDeExcel.de(descarga.nombre(), salida -> salida.write(descarga.contenido()));
    }
}
