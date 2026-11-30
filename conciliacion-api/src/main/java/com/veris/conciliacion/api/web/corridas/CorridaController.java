package com.veris.conciliacion.api.web.corridas;

import com.veris.conciliacion.api.web.comun.ErrorDeLaApi;
import com.veris.conciliacion.api.web.comun.UsuarioAutenticado;
import com.veris.conciliacion.batch.aplicacion.catalogos.CatalogoQueryService;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService.DetalleDeCorrida;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService.ResultadosDeCorrida;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaService;
import com.veris.conciliacion.core.canonical.Money;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Lanzar una corrida y consultarla (OPA-013, OPA-014; HU-019, HU-024, HU-026). */
@RestController
public class CorridaController {

    private static final String EN_EJECUCION = "EN_EJECUCION";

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
                null,
                null,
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
