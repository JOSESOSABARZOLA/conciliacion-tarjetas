package com.veris.conciliacion.api.web.corridas;

import com.veris.conciliacion.api.web.comun.ErrorDeLaApi;
import com.veris.conciliacion.api.web.comun.UsuarioAutenticado;
import com.veris.conciliacion.api.web.errores.PaginaResponse;
import com.veris.conciliacion.batch.aplicacion.catalogos.CatalogoQueryService;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService.CorridaResumida;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService.DetalleDeCorrida;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService.FiltrosDeCorridas;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService.PaginaDeCorridas;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService.ResultadosDeCorrida;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaService;
import com.veris.conciliacion.core.canonical.Money;
import com.veris.conciliacion.core.control.TerminoDeControl;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.Optional;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Lanzar una corrida y consultarla (OPA-013, OPA-014; HU-019, HU-024, HU-026). */
@RestController
public class CorridaController {

    private static final String EN_EJECUCION = "EN_EJECUCION";
    private static final int TAMANO_MAXIMO = 500;
    private static final Set<String> ORDENES = Set.of("iniciadaAt,desc", "iniciadaAt,asc");

    private final CorridaService corridas;
    private final CorridaQueryService consultas;
    private final CatalogoQueryService catalogos;

    public CorridaController(CorridaService corridas, CorridaQueryService consultas, CatalogoQueryService catalogos) {
        this.corridas = corridas;
        this.consultas = consultas;
        this.catalogos = catalogos;
    }

    /** El job corre después de responder: el avance se mira consultando la corrida (CA-026-01). */
    @PostMapping("/api/v1/corridas")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public CorridaCrearResponse lanzar(
            @Valid @RequestBody CorridaCrearRequest cuerpo, @AuthenticationPrincipal UsuarioAutenticado usuario) {
        String banco = catalogos
                .codigoDeBanco(cuerpo.bancoId())
                .orElseThrow(() -> ErrorDeLaApi.campoNoValido("bancoId", "no existe el banco " + cuerpo.bancoId()));
        long corridaId = corridas.lanzar(banco, cuerpo.corteId(), usuario.id()).corridaId();
        return new CorridaCrearResponse(corridaId, EN_EJECUCION);
    }

    @GetMapping("/api/v1/corridas/{id}")
    public CorridaResponse corrida(@PathVariable("id") long id) {
        DetalleDeCorrida corrida =
                consultas.detalle(id).orElseThrow(() -> ErrorDeLaApi.noEncontrado("No existe la corrida " + id));
        return new CorridaResponse(
                corrida.id(),
                corrida.tipo(),
                corrida.corridaOrigenId(),
                corrida.estado(),
                corrida.packVersion(),
                corrida.gitCommit(),
                corrida.parametrosVersionId(),
                corrida.parametrosHash(),
                corrida.iniciadaAt(),
                corrida.finalizadaAt(),
                corrida.resultados().map(CorridaController::resultados).orElse(null),
                corrida.resultados().map(CorridaController::montos).orElse(null),
                corrida.resultados()
                        .flatMap(CorridaQueryService::pctCruce)
                        .map(BigDecimal::toPlainString)
                        .orElse(null),
                null,
                new CorridaResponse.Desglose(
                        corrida.desglose().getOrDefault("COMISION", Money.CERO).toString(),
                        corrida.desglose().getOrDefault("IVA", Money.CERO).toString(),
                        corrida.desglose().getOrDefault("RENTA", Money.CERO).toString()),
                corrida.insumos().stream()
                        .map(insumo -> new CorridaResponse.Insumo(
                                insumo.archivoId(), insumo.nombre(), insumo.tipo(), insumo.hash(), insumo.recibidoAt()))
                        .toList());
    }

    /** Las corridas, con filtros y páginas (OPA-012), de la más reciente a la más antigua o al revés. */
    @GetMapping("/api/v1/corridas")
    public PaginaResponse<CorridaResumenResponse> lista(
            @RequestParam(name = "bancoId", required = false) Long bancoId,
            @RequestParam(name = "corteId", required = false) Long corteId,
            @RequestParam(name = "periodo", required = false) String periodo,
            @RequestParam(name = "tipo", required = false) String tipo,
            @RequestParam(name = "estado", required = false) String estado,
            @RequestParam(name = "page", defaultValue = "0") int pagina,
            @RequestParam(name = "size", defaultValue = "50") int tamano,
            @RequestParam(name = "sort", defaultValue = "iniciadaAt,desc") String orden) {
        if (pagina < 0) {
            throw ErrorDeLaApi.campoNoValido("page", "no puede ser negativa");
        }
        if (tamano < 1 || tamano > TAMANO_MAXIMO) {
            throw ErrorDeLaApi.campoNoValido("size", "debe estar entre 1 y " + TAMANO_MAXIMO);
        }
        if (!ORDENES.contains(orden)) {
            throw ErrorDeLaApi.campoNoValido("sort", "debe ser uno de " + ORDENES);
        }
        PaginaDeCorridas resultado = consultas.lista(
                new FiltrosDeCorridas(
                        Optional.ofNullable(bancoId),
                        Optional.ofNullable(corteId),
                        Optional.ofNullable(tipo),
                        Optional.ofNullable(estado),
                        Optional.ofNullable(periodo).map(CorridaController::periodo)),
                orden.endsWith(",desc"),
                pagina,
                tamano);
        return new PaginaResponse<>(
                resultado.contenido().stream().map(CorridaController::resumen).toList(),
                resultado.pagina(),
                resultado.tamano(),
                resultado.totalElementos(),
                resultado.totalPaginas());
    }

    /** Una corrida en una lista, como la devuelven la lista y el corte. */
    public static CorridaResumenResponse resumen(CorridaResumida corrida) {
        return new CorridaResumenResponse(
                corrida.id(),
                corrida.bancoId(),
                corrida.corteId(),
                corrida.tipo(),
                corrida.estado(),
                corrida.iniciadaAt(),
                corrida.finalizadaAt().orElse(null),
                corrida.cuadra().orElse(null),
                corrida.pctCruce().map(BigDecimal::toPlainString).orElse(null));
    }

    private static YearMonth periodo(String texto) {
        try {
            return YearMonth.parse(texto);
        } catch (DateTimeParseException e) {
            throw ErrorDeLaApi.campoNoValido("periodo", "debe ser un mes AAAA-MM");
        }
    }

    private static CorridaResponse.Montos montos(ResultadosDeCorrida resultados) {
        return new CorridaResponse.Montos(
                resultados.monto(TerminoDeControl.CONCILIADAS.clave()).toString(),
                resultados.monto(TerminoDeControl.PENDIENTES_LEGITIMAS.clave()).toString(),
                resultados.monto(TerminoDeControl.ERRORES_ABIERTOS.clave()).toString(),
                resultados.monto(TerminoDeControl.SOBRANTES.clave()).toString(),
                resultados.monto("excluidas").toString(),
                resultados.monto(TerminoDeControl.RECHAZADAS.clave()).toString(),
                resultados.monto(TerminoDeControl.PROPUESTAS_DEBILES.clave()).toString());
    }

    private static CorridaResponse.Resultados resultados(ResultadosDeCorrida resultados) {
        return new CorridaResponse.Resultados(
                resultados.conteo("conciliadas"),
                resultados.conteo("pendientes_legitimas"),
                resultados.conteo("errores_abiertos"),
                resultados.conteo("sobrantes"),
                resultados.conteo("excluidas"),
                resultados.conteo("rechazadas"),
                resultados.conteo("propuestas_debiles"),
                resultados.conteo("total"),
                resultados.monto("total").toString(),
                new CorridaResponse.Diferencia(
                        resultados.diferenciaConteo(),
                        resultados.diferenciaMonto().toString()),
                resultados.avisos(),
                resultados.cuadra());
    }
}
