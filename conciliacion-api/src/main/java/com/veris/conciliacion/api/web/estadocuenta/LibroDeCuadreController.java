package com.veris.conciliacion.api.web.estadocuenta;

import com.veris.conciliacion.api.web.comun.DescargaDeExcel;
import com.veris.conciliacion.api.web.comun.ErrorDeLaApi;
import com.veris.conciliacion.api.web.comun.UsuarioAutenticado;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.LibroDeCuadreService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

/**
 * El libro de cuadre de un corte (SCR-011; OPA-084; AP-286): la base normalizada, la tabla dinámica y el cruce con el
 * banco en Excel, generado al momento y auditado. Lo descargan los roles que ven el estado de cuenta (D-L4).
 */
@RestController
public class LibroDeCuadreController {

    private final LibroDeCuadreService libros;

    public LibroDeCuadreController(LibroDeCuadreService libros) {
        this.libros = libros;
    }

    @GetMapping("/api/v1/cortes/{id}/libro-de-cuadre.xlsx")
    public ResponseEntity<StreamingResponseBody> libro(
            @PathVariable("id") long corteId, @AuthenticationPrincipal UsuarioAutenticado usuario) {
        LibroDeCuadreService.Descarga descarga = libros.generar(corteId, usuario.id())
                .orElseThrow(() -> ErrorDeLaApi.noEncontrado("No existe el corte " + corteId));
        return DescargaDeExcel.de(descarga.nombre(), salida -> salida.write(descarga.contenido()));
    }
}
