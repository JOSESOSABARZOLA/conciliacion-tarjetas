package com.veris.conciliacion.api.web.exportaciones;

import com.veris.conciliacion.api.web.comun.DescargaDeExcel;
import com.veris.conciliacion.api.web.comun.ErrorDeLaApi;
import com.veris.conciliacion.api.web.comun.UsuarioAutenticado;
import com.veris.conciliacion.api.web.errores.PaginaResponse;
import com.veris.conciliacion.api.web.exportaciones.ExportacionResponses.ExportableResponse;
import com.veris.conciliacion.batch.aplicacion.exportacion.ExportableService;
import com.veris.conciliacion.batch.aplicacion.exportacion.ExportableService.Descarga;
import com.veris.conciliacion.batch.aplicacion.exportacion.ExportableService.PaginaDeExportables;
import java.util.Optional;
import java.util.Set;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

/**
 * Los exportables del periodo (SCR-015; HU-052): el Excel de lo conciliado y el de los errores de un corte, que quedan
 * registrados con su huella, y su historial (OPA-047 a OPA-049; AP-228).
 */
@RestController
public class ExportableController {

    private static final int TAMANO_MAXIMO = 500;
    private static final Set<String> TIPOS = Set.of(ExportableService.CONCILIADO, ExportableService.ERRORES);

    private final ExportableService exportables;

    public ExportableController(ExportableService exportables) {
        this.exportables = exportables;
    }

    @GetMapping("/api/v1/cortes/{id}/exportables/conciliado.xlsx")
    public ResponseEntity<StreamingResponseBody> conciliado(
            @PathVariable("id") long corteId, @AuthenticationPrincipal UsuarioAutenticado usuario) {
        return descarga(exportables.conciliado(corteId, usuario.id()));
    }

    @GetMapping("/api/v1/cortes/{id}/exportables/errores.xlsx")
    public ResponseEntity<StreamingResponseBody> errores(
            @PathVariable("id") long corteId, @AuthenticationPrincipal UsuarioAutenticado usuario) {
        return descarga(exportables.errores(corteId, usuario.id()));
    }

    /** El Excel archivado, tal cual, tras comprobar su huella (OPA-079; AP-231). */
    @GetMapping("/api/v1/exportables/{id}/archivo")
    public ResponseEntity<StreamingResponseBody> archivado(
            @PathVariable("id") long exportableId, @AuthenticationPrincipal UsuarioAutenticado usuario) {
        return descarga(exportables.archivado(exportableId, usuario.id()));
    }

    @GetMapping("/api/v1/exportables")
    public PaginaResponse<ExportableResponse> historial(
            @RequestParam(name = "bancoId", required = false) Long bancoId,
            @RequestParam(name = "periodo", required = false) String periodo,
            @RequestParam(name = "tipo", required = false) String tipo,
            @RequestParam(name = "page", defaultValue = "0") int pagina,
            @RequestParam(name = "size", defaultValue = "50") int tamano) {
        if (pagina < 0) {
            throw ErrorDeLaApi.campoNoValido("page", "no puede ser negativa");
        }
        if (tamano < 1 || tamano > TAMANO_MAXIMO) {
            throw ErrorDeLaApi.campoNoValido("size", "debe estar entre 1 y " + TAMANO_MAXIMO);
        }
        if (tipo != null && !TIPOS.contains(tipo)) {
            throw ErrorDeLaApi.campoNoValido("tipo", "debe ser uno de " + TIPOS);
        }
        PaginaDeExportables resultado = exportables.historial(
                Optional.ofNullable(bancoId), Optional.ofNullable(periodo), Optional.ofNullable(tipo), pagina, tamano);
        return new PaginaResponse<>(
                resultado.contenido().stream()
                        .map(exportable -> new ExportableResponse(
                                exportable.id(),
                                exportable.tipo(),
                                exportable.bancoId().orElse(null),
                                exportable.periodo().orElse(null),
                                exportable.corridaId().orElse(null),
                                exportable.totalFilas(),
                                exportable.hash(),
                                exportable.generadoAt(),
                                exportable.generadoPor()))
                        .toList(),
                resultado.pagina(),
                resultado.tamano(),
                resultado.totalElementos(),
                resultado.totalPaginas());
    }

    private static ResponseEntity<StreamingResponseBody> descarga(Descarga descarga) {
        return DescargaDeExcel.de(descarga.nombre(), salida -> salida.write(descarga.contenido()));
    }
}
