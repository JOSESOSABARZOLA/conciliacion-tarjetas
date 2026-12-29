package com.veris.conciliacion.api.web.sobrantes;

import com.veris.conciliacion.api.web.comun.ErrorDeLaApi;
import com.veris.conciliacion.api.web.comun.UsuarioAutenticado;
import com.veris.conciliacion.api.web.errores.ErrorController;
import com.veris.conciliacion.api.web.errores.ErrorResponse;
import com.veris.conciliacion.api.web.errores.PaginaResponse;
import com.veris.conciliacion.batch.aplicacion.errores.ErrorConciliacionQueryService;
import com.veris.conciliacion.batch.aplicacion.errores.SobranteQueryService;
import com.veris.conciliacion.batch.aplicacion.errores.SobranteQueryService.FiltrosDeSobrantes;
import com.veris.conciliacion.batch.aplicacion.errores.SobranteQueryService.OrdenDeSobrantes;
import com.veris.conciliacion.batch.aplicacion.errores.SobranteQueryService.PaginaDeSobrantes;
import com.veris.conciliacion.batch.aplicacion.errores.SobranteQueryService.SobranteListado;
import com.veris.conciliacion.batch.aplicacion.errores.SobranteService;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Los sobrantes (SCR-010; HU-039, HU-040): activos e histórico, derivar y devolver a errores (AP-225). */
@RestController
public class SobranteController {

    private static final int TAMANO_MAXIMO = 500;
    private static final int BUSQUEDA_MAXIMA = 100;
    private static final Map<String, OrdenDeSobrantes> ORDENES = Map.of(
            "fecha,desc", OrdenDeSobrantes.FECHA_DESC,
            "fecha,asc", OrdenDeSobrantes.FECHA_ASC,
            "valor,desc", OrdenDeSobrantes.VALOR_DESC,
            "valor,asc", OrdenDeSobrantes.VALOR_ASC);

    private final SobranteQueryService consultas;
    private final SobranteService sobrantes;
    private final ErrorConciliacionQueryService errores;

    public SobranteController(
            SobranteQueryService consultas, SobranteService sobrantes, ErrorConciliacionQueryService errores) {
        this.consultas = consultas;
        this.sobrantes = sobrantes;
        this.errores = errores;
    }

    @GetMapping("/api/v1/sobrantes")
    public PaginaResponse<SobranteResponse> lista(
            @RequestParam(name = "bancoId", required = false) Long bancoId,
            @RequestParam(name = "corteId", required = false) Long corteId,
            @RequestParam(name = "estado", required = false) String estado,
            @RequestParam(name = "q", required = false) String texto,
            @RequestParam(name = "desde", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate desde,
            @RequestParam(name = "hasta", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate hasta,
            @RequestParam(name = "page", defaultValue = "0") int pagina,
            @RequestParam(name = "size", defaultValue = "50") int tamano,
            @RequestParam(name = "sort", defaultValue = "fecha,desc") String orden) {
        if (pagina < 0) {
            throw ErrorDeLaApi.campoNoValido("page", "no puede ser negativa");
        }
        if (tamano < 1 || tamano > TAMANO_MAXIMO) {
            throw ErrorDeLaApi.campoNoValido("size", "debe estar entre 1 y " + TAMANO_MAXIMO);
        }
        OrdenDeSobrantes elegido = Optional.ofNullable(ORDENES.get(orden))
                .orElseThrow(() -> ErrorDeLaApi.campoNoValido("sort", "debe ser uno de " + ORDENES.keySet()));
        Optional<String> buscado = Optional.ofNullable(texto).map(String::strip).filter(limpio -> !limpio.isEmpty());
        if (buscado.map(String::length).orElse(0) > BUSQUEDA_MAXIMA) {
            throw ErrorDeLaApi.campoNoValido("q", "no puede pasar de " + BUSQUEDA_MAXIMA + " caracteres");
        }
        PaginaDeSobrantes resultado = consultas.lista(
                new FiltrosDeSobrantes(
                        Optional.ofNullable(bancoId),
                        Optional.ofNullable(corteId),
                        Optional.ofNullable(estado),
                        buscado,
                        Optional.ofNullable(desde),
                        Optional.ofNullable(hasta)),
                elegido,
                pagina,
                tamano);
        return new PaginaResponse<>(
                resultado.contenido().stream()
                        .map(SobranteController::respuesta)
                        .toList(),
                resultado.pagina(),
                resultado.tamano(),
                resultado.totalElementos(),
                resultado.totalPaginas());
    }

    /** Confirma la derivación de sobrantes ya registrados, de forma idempotente (AP-225). */
    @PostMapping("/api/v1/sobrantes/derivar")
    public SobranteDerivarResponse derivar(@Valid @RequestBody SobranteDerivarRequest peticion) {
        return new SobranteDerivarResponse(sobrantes.derivar(List.copyOf(peticion.sobranteIds())).stream()
                .map(derivado -> new SobranteDerivarResponse.Derivado(derivado.sobranteId(), derivado.estado()))
                .toList());
    }

    /** El sobrante se anula y su vale vuelve a la bandeja con un error nuevo (AP-028; AP-225). */
    @PostMapping("/api/v1/sobrantes/{id}/devolver-a-errores")
    public ErrorResponse devolverAErrores(
            @PathVariable("id") long id,
            @Valid @RequestBody SobranteDevolverRequest peticion,
            @AuthenticationPrincipal UsuarioAutenticado usuario) {
        consultas.porId(id).orElseThrow(() -> ErrorDeLaApi.noEncontrado("No existe el sobrante " + id));
        long error = sobrantes.devolverAErrores(id, peticion.motivo().strip(), usuario.id());
        return ErrorController.respuesta(errores.porId(error).orElseThrow());
    }

    private static SobranteResponse respuesta(SobranteListado sobrante) {
        return new SobranteResponse(
                sobrante.id(),
                sobrante.fecha(),
                sobrante.valor().toString(),
                sobrante.bancoLiquidador(),
                sobrante.textoTransaccion(),
                new SobranteResponse.Verificacion(
                        sobrante.verificacion().sinCruce(),
                        sobrante.verificacion().sinCuentaPorCobrar(),
                        sobrante.verificacion().sinPropuestaDebil()),
                sobrante.estado(),
                sobrante.documentoErp().orElse(null),
                sobrante.transaccionId(),
                sobrante.corteId().orElse(null),
                sobrante.estadoCorte().orElse(null));
    }
}
