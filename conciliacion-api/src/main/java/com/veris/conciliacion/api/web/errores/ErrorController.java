package com.veris.conciliacion.api.web.errores;

import com.veris.conciliacion.api.web.comun.ErrorDeLaApi;
import com.veris.conciliacion.api.web.comun.UsuarioAutenticado;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaService;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaService.Reproceso;
import com.veris.conciliacion.batch.aplicacion.corte.CorteQueryService;
import com.veris.conciliacion.batch.aplicacion.errores.CausaDeErrorQueryService.CausaDelError;
import com.veris.conciliacion.batch.aplicacion.errores.CausaDeErrorQueryService.Parecido;
import com.veris.conciliacion.batch.aplicacion.errores.ErrorConciliacionQueryService;
import com.veris.conciliacion.batch.aplicacion.errores.ErrorConciliacionQueryService.ErrorDeLaBandeja;
import com.veris.conciliacion.batch.aplicacion.errores.ErrorConciliacionQueryService.PaginaDeErrores;
import com.veris.conciliacion.batch.aplicacion.errores.ErrorConciliacionQueryService.ResumenDeErrores;
import com.veris.conciliacion.batch.aplicacion.errores.ErrorConciliacionService;
import com.veris.conciliacion.batch.aplicacion.errores.ErrorConciliacionService.Accion;
import com.veris.conciliacion.batch.aplicacion.errores.ErrorConciliacionService.ResultadoDeAccion;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import com.veris.conciliacion.core.canonical.Money;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * La bandeja de errores de un corte (SCR-008; HU-036 a HU-038): resumen y bandeja (OPA-025, OPA-026), acciones
 * (OPA-027), asignar la investigación (OPA-028) y reprocesar solo lo pendiente (OPA-029). Solo descartar e investigar
 * están disponibles (AP-223).
 */
@RestController
public class ErrorController {

    /** El máximo de una página (DOC-015 §5.4.1). */
    private static final int TAMANO_MAXIMO = 500;

    /** Los roles que pueden investigar un error (AP-223): los que operan. */
    private static final Set<String> INVESTIGAN = Set.of("ANALISTA", "CONTADORA", "ADMIN");

    private final ErrorConciliacionQueryService errores;
    private final ErrorConciliacionService tratamiento;
    private final CorridaService corridas;
    private final CorteQueryService cortes;
    private final UsuarioQueryService usuarios;

    public ErrorController(
            ErrorConciliacionQueryService errores,
            ErrorConciliacionService tratamiento,
            CorridaService corridas,
            CorteQueryService cortes,
            UsuarioQueryService usuarios) {
        this.errores = errores;
        this.tratamiento = tratamiento;
        this.corridas = corridas;
        this.cortes = cortes;
        this.usuarios = usuarios;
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
                                motivo.accionSugerida(),
                                motivo.causas().stream()
                                        .map(causa -> new ErrorResumenResponse.PorCausa(
                                                causa.causa(), causa.etiqueta(), causa.cantidad()))
                                        .toList()))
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

    /** Cada error en su transacción: la respuesta dice qué se aplicó y qué no, fila por fila (TRX-09). */
    @PostMapping("/api/v1/errores/acciones")
    public ErrorAccionesResponse acciones(
            @Valid @RequestBody ErrorAccionesRequest peticion, @AuthenticationPrincipal UsuarioAutenticado usuario) {
        Optional<String> justificacion = Optional.ofNullable(
                        peticion.parametros().justificacion())
                .map(String::strip)
                .filter(texto -> !texto.isEmpty());
        if (peticion.accion() == Accion.DESCARTAR && justificacion.isEmpty()) {
            throw ErrorDeLaApi.campoNoValido("parametros.justificacion", "es obligatoria para descartar (VF-27)");
        }
        if (peticion.accion() == Accion.CONCILIAR_VARIAS_LINEAS && justificacion.isEmpty()) {
            throw ErrorDeLaApi.campoNoValido(
                    "parametros.justificacion", "es obligatoria para conciliar con varias líneas (AP-364)");
        }
        if (peticion.accion() == Accion.ACEPTAR_AJUSTE && justificacion.isEmpty()) {
            throw ErrorDeLaApi.campoNoValido(
                    "parametros.justificacion", "es obligatoria para aceptar una diferencia (AP-367)");
        }
        if (peticion.accion() == Accion.ACEPTAR_AJUSTE && peticion.parametros().importeAlErp() == null) {
            throw ErrorDeLaApi.campoNoValido(
                    "parametros.importeAlErp", "es obligatorio para aceptar una diferencia: VALE o CXC (AP-367)");
        }
        ResultadoDeAccion resultado = tratamiento.aplicar(
                peticion.accion(),
                List.copyOf(peticion.errorIds()),
                justificacion,
                Optional.ofNullable(peticion.parametros().importeAlErp()),
                usuario.id());
        return new ErrorAccionesResponse(
                resultado.aplicados().stream()
                        .map(aplicado -> new ErrorAccionesResponse.Aplicado(aplicado.errorId(), aplicado.estado()))
                        .toList(),
                resultado.rechazados().stream()
                        .map(rechazado -> new ErrorAccionesResponse.Rechazado(
                                rechazado.errorId(), rechazado.quePaso(), rechazado.porQue()))
                        .toList());
    }

    /** El error queda en investigación, asignado a un usuario activo que opera (AP-223). */
    @PatchMapping("/api/v1/errores/{id}")
    public ErrorResponse investigar(
            @PathVariable("id") long errorId,
            @Valid @RequestBody ErrorAsignarRequest peticion,
            @AuthenticationPrincipal UsuarioAutenticado usuario) {
        errores.porId(errorId).orElseThrow(() -> ErrorDeLaApi.noEncontrado("No existe el error " + errorId));
        boolean puede = usuarios.activo(peticion.asignadoA())
                .map(asignado -> INVESTIGAN.contains(asignado.rol()))
                .orElse(false);
        if (!puede) {
            throw ErrorDeLaApi.campoNoValido(
                    "asignadoA", "debe ser un usuario activo con rol de analista, contadora o administrador");
        }
        tratamiento.investigar(errorId, peticion.asignadoA(), usuario.id());
        return respuesta(errores.porId(errorId).orElseThrow());
    }

    /** Vuelve a cruzar solo los errores abiertos; el avance se sigue con la corrida (OPA-016). */
    @PostMapping("/api/v1/cortes/{id}/reproceso")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ReprocesoResponse reprocesar(
            @PathVariable("id") long corteId, @AuthenticationPrincipal UsuarioAutenticado usuario) {
        existe(corteId);
        Reproceso reproceso = corridas.reprocesar(corteId, usuario.id());
        return new ReprocesoResponse(reproceso.corridaId(), "REPROCESO_ERRORES", reproceso.alcance());
    }

    private void existe(long corteId) {
        if (cortes.porId(corteId).isEmpty()) {
            throw ErrorDeLaApi.noEncontrado("No existe el corte " + corteId);
        }
    }

    /** Un error como lo devuelve la API, también al devolver un sobrante a errores. */
    public static ErrorResponse respuesta(ErrorDeLaBandeja error) {
        Optional<Parecido> parecido = error.causa().flatMap(CausaDelError::parecido);
        return new ErrorResponse(
                error.id(),
                error.transaccionId(),
                error.voucher(),
                error.lote(),
                error.autorizacion(),
                texto(error.valorBanco()),
                texto(error.valorErp()),
                texto(error.diferencia()),
                parecido.map(uno -> texto(uno.valor())).orElse(null),
                parecido.map(uno -> texto(uno.diferencia())).orElse(null),
                error.motivo(),
                error.causa().map(causa -> causa.causa().name()).orElse(null),
                diagnostico(error),
                error.accionesDisponibles(),
                error.estado(),
                error.corridaResolucionId().orElse(null),
                error.asignadoA()
                        .map(asignado -> new ErrorResponse.Asignado(asignado.id(), asignado.nombre()))
                        .orElse(null));
    }

    /** El de su causa, si la explica; si no, el de su motivo (AP-405). */
    private static ErrorResponse.Diagnostico diagnostico(ErrorDeLaBandeja error) {
        return error.causa()
                .flatMap(CausaDelError::explicacion)
                .map(explicacion -> new ErrorResponse.Diagnostico(
                        explicacion.quePaso(), explicacion.etiqueta(), explicacion.queHacer()))
                .orElseGet(() -> new ErrorResponse.Diagnostico(error.detalle(), error.etiqueta(), error.queHacer()));
    }

    private static String texto(Money importe) {
        return importe == null ? null : importe.toString();
    }
}
