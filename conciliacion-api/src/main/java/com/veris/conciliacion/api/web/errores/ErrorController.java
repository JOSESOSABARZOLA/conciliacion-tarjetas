package com.veris.conciliacion.api.web.errores;

import com.veris.conciliacion.api.web.comun.ErrorDeLaApi;
import com.veris.conciliacion.batch.aplicacion.corte.CorteQueryService;
import com.veris.conciliacion.batch.aplicacion.errores.ErrorConciliacionQueryService;
import com.veris.conciliacion.batch.aplicacion.errores.ErrorConciliacionQueryService.ErrorDeLaBandeja;
import com.veris.conciliacion.batch.aplicacion.errores.ErrorConciliacionQueryService.PaginaDeErrores;
import com.veris.conciliacion.batch.aplicacion.errores.ErrorConciliacionQueryService.ResumenDeErrores;
import com.veris.conciliacion.core.canonical.Money;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** La bandeja de errores de un corte (OPA-020, OPA-021; HU-036). */
@RestController
public class ErrorController {

    /** El máximo de una página (DOC-015 §5.4.1). */
    private static final int TAMANO_MAXIMO = 500;

    private final ErrorConciliacionQueryService errores;
    private final CorteQueryService cortes;

    public ErrorController(ErrorConciliacionQueryService errores, CorteQueryService cortes) {
        this.errores = errores;
        this.cortes = cortes;
    }

    @GetMapping("/api/v1/cortes/{id}/errores/resumen")
    public ErrorResumenResponse resumen(@PathVariable("id") long corteId) {
        existe(corteId);
        ResumenDeErrores resumen = errores.resumen(corteId);
        return new ErrorResumenResponse(
                resumen.pendientes(),
                resumen.resueltos(),
                resumen.porMotivo().stream()
                        .map(motivo -> new ErrorResumenResponse.PorMotivo(
                                motivo.motivo(),
                                motivo.etiqueta(),
                                motivo.cantidad(),
                                motivo.monto().toString(),
                                null))
                        .toList());
    }

    /** Los errores en orden de id; el contrato admite {@code sort}, pero todavía no hay otro orden permitido. */
    @GetMapping("/api/v1/cortes/{id}/errores")
    public PaginaResponse<ErrorResponse> bandeja(
            @PathVariable("id") long corteId,
            @RequestParam(name = "motivo", required = false) String motivo,
            @RequestParam(name = "estado", required = false) String estado,
            @RequestParam(name = "page", defaultValue = "0") int pagina,
            @RequestParam(name = "size", defaultValue = "50") int tamano,
            @RequestParam(name = "sort", required = false) String orden) {
        if (tamano > TAMANO_MAXIMO) {
            throw new ErrorDeLaApi(400, "PAGINA_DEMASIADO_GRANDE", "Una página tiene como máximo " + TAMANO_MAXIMO);
        }
        if (pagina < 0 || tamano < 1) {
            throw ErrorDeLaApi.campoNoValido(pagina < 0 ? "page" : "size", "debe ser positivo");
        }
        if (orden != null) {
            throw new ErrorDeLaApi(400, "ORDEN_NO_PERMITIDO", "La bandeja no admite otro orden que el de llegada");
        }
        existe(corteId);
        PaginaDeErrores resultado = errores.bandeja(corteId, motivo, estado, pagina, tamano);
        return new PaginaResponse<>(
                resultado.contenido().stream().map(ErrorController::respuesta).toList(),
                resultado.pagina(),
                resultado.tamano(),
                resultado.totalElementos(),
                resultado.totalPaginas());
    }

    private void existe(long corteId) {
        if (cortes.porId(corteId).isEmpty()) {
            throw ErrorDeLaApi.noEncontrado("No existe el corte " + corteId);
        }
    }

    private static ErrorResponse respuesta(ErrorDeLaBandeja error) {
        return new ErrorResponse(
                error.id(),
                error.transaccionId(),
                error.voucher(),
                error.lote(),
                error.autorizacion(),
                texto(error.valorBanco()),
                texto(error.valorErp()),
                texto(error.diferencia()),
                error.motivo(),
                new ErrorResponse.Diagnostico(error.detalle(), error.etiqueta(), null),
                List.of(),
                error.estado(),
                null,
                null);
    }

    private static String texto(Money importe) {
        return importe == null ? null : importe.toString();
    }
}
