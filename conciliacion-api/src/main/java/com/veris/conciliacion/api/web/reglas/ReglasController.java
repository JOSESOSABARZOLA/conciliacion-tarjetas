package com.veris.conciliacion.api.web.reglas;

import com.veris.conciliacion.api.web.comun.ErrorDeLaApi;
import com.veris.conciliacion.batch.aplicacion.parametros.ReglasQueryService;
import com.veris.conciliacion.batch.aplicacion.parametros.ReglasQueryService.Reglas;
import com.veris.conciliacion.batch.aplicacion.parametros.ReglasQueryService.VersionDeReglas;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

/** Las reglas por liquidador (SCR-018; HU-060): versiones, reglas y diferencias (OPA-059 a OPA-061; AP-231). */
@RestController
public class ReglasController {

    private final ReglasQueryService reglas;

    public ReglasController(ReglasQueryService reglas) {
        this.reglas = reglas;
    }

    @GetMapping("/api/v1/bank-packs")
    public List<VersionDeReglasResponse> versiones(@RequestParam(name = "bancoId", required = false) Long bancoId) {
        return reglas.versiones(Optional.ofNullable(bancoId)).stream()
                .map(ReglasController::respuesta)
                .toList();
    }

    @GetMapping("/api/v1/bank-packs/{id}")
    public ReglasDelLiquidadorResponse reglas(@PathVariable("id") long id) {
        Reglas encontradas =
                reglas.reglas(id).orElseThrow(() -> ErrorDeLaApi.noEncontrado("No existe la versión de reglas " + id));
        VersionDeReglas version = encontradas.version();
        return new ReglasDelLiquidadorResponse(
                version.id(),
                version.ambito(),
                version.bancoId().orElse(null),
                version.packVersion(),
                version.gitCommit(),
                version.desplegadoAt(),
                version.vigente(),
                encontradas.config(),
                encontradas.parametrosEfectivos().stream()
                        .map(parametro -> new ParametroEfectivoResponse(
                                parametro.clave(),
                                parametro.valor(),
                                parametro.fuente().orElse(null),
                                parametro.origen(),
                                null))
                        .toList());
    }

    /** Qué cambió de {@code contra} a esta versión. */
    @GetMapping("/api/v1/bank-packs/{id}/diff")
    public List<DiferenciaDeReglasResponse> diferencias(
            @PathVariable("id") long id, @RequestParam(name = "contra") long contra) {
        return reglas
                .diferencias(id, contra)
                .orElseThrow(() -> ErrorDeLaApi.noEncontrado("No existe la versión de reglas " + id + " o " + contra))
                .stream()
                .map(diferencia -> new DiferenciaDeReglasResponse(
                        diferencia.archivo(),
                        diferencia.ruta(),
                        diferencia.cambio(),
                        diferencia.antes(),
                        diferencia.despues()))
                .toList();
    }

    private static VersionDeReglasResponse respuesta(VersionDeReglas version) {
        return new VersionDeReglasResponse(
                version.id(),
                version.ambito(),
                version.bancoId().orElse(null),
                version.packVersion(),
                version.gitCommit(),
                version.desplegadoAt(),
                version.vigente());
    }

    /** Esquema {@code VersionDeReglas}. */
    public record VersionDeReglasResponse(
            long id,
            String ambito,
            Long bancoId,
            String packVersion,
            String gitCommit,
            OffsetDateTime desplegadoAt,
            boolean vigente) {}

    /** Esquema {@code ReglasDelLiquidador}. */
    public record ReglasDelLiquidadorResponse(
            long id,
            String ambito,
            Long bancoId,
            String packVersion,
            String gitCommit,
            OffsetDateTime desplegadoAt,
            boolean vigente,
            JsonNode config,
            List<ParametroEfectivoResponse> parametrosEfectivos) {}

    /** Esquema {@code ParametroEfectivo}; {@code versionId} es nulo mientras mande el pack. */
    public record ParametroEfectivoResponse(
            String clave, JsonNode valor, String fuente, String origen, Long versionId) {}

    /** Esquema {@code DiferenciaDeReglas}. */
    public record DiferenciaDeReglasResponse(
            String archivo, String ruta, String cambio, JsonNode antes, JsonNode despues) {}
}
