package com.veris.conciliacion.api.web.cortes;

import com.veris.conciliacion.api.web.comun.ErrorDeLaApi;
import com.veris.conciliacion.api.web.corridas.CorridaController;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService.DetalleDeCorrida;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService.EtapasDelCorte;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService.ResultadosDeCorrida;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService.UltimaCorrida;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService.UltimaDelCorte;
import com.veris.conciliacion.batch.aplicacion.corte.CorteQueryService;
import com.veris.conciliacion.batch.aplicacion.corte.CorteQueryService.CorteDeBanco;
import com.veris.conciliacion.batch.aplicacion.errores.ErrorConciliacionQueryService;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService;
import com.veris.conciliacion.batch.aplicacion.voucher.LiquidacionQueryService;
import com.veris.conciliacion.core.control.TerminoDeControl;
import java.util.List;
import java.util.Optional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Los cortes de un banco (OPA-074): de dónde parte el panel para conciliar. */
@RestController
public class CorteController {

    private final CorteQueryService cortes;
    private final CorridaQueryService corridas;
    private final IngestaQueryService ingesta;
    private final ErrorConciliacionQueryService errores;
    private final LiquidacionQueryService liquidaciones;

    public CorteController(
            CorteQueryService cortes,
            CorridaQueryService corridas,
            IngestaQueryService ingesta,
            ErrorConciliacionQueryService errores,
            LiquidacionQueryService liquidaciones) {
        this.cortes = cortes;
        this.corridas = corridas;
        this.ingesta = ingesta;
        this.errores = errores;
        this.liquidaciones = liquidaciones;
    }

    /**
     * Un corte (OPA-073, SCR-006): sus liquidaciones, lo que falta para cerrarlo según su última corrida completada y
     * todas sus corridas, de la más reciente a la más antigua.
     */
    @GetMapping("/api/v1/cortes/{id}")
    public CorteDetalleResponse corte(@PathVariable("id") long id) {
        CorteDeBanco corte = cortes.porId(id).orElseThrow(() -> ErrorDeLaApi.noEncontrado("No existe el corte " + id));
        Optional<ResultadosDeCorrida> resultados = corridas.ultimaCompletada(id)
                .map(UltimaCorrida::id)
                .flatMap(corridas::detalle)
                .flatMap(DetalleDeCorrida::resultados);
        EtapasDelCorte etapas = corridas.etapas(id);
        return new CorteDetalleResponse(
                corte.id(),
                corte.bancoId(),
                corte.fechaDesde(),
                corte.fechaHasta(),
                corte.estado(),
                corte.estado(),
                null,
                List.of(),
                liquidaciones.delCorte(id).stream()
                        .map(liquidacion -> new CorteDetalleResponse.Liquidacion(
                                liquidacion.numeroLiquidacion(), liquidacion.fechaCorte()))
                        .toList(),
                new CorteDetalleResponse.Checklist(
                        errores.abiertosDelCorte(id),
                        resultados
                                .map(r -> r.conteo(TerminoDeControl.PROPUESTAS_DEBILES.clave()))
                                .orElse(0L),
                        resultados
                                .map(r -> r.conteo(TerminoDeControl.SOBRANTES.clave()))
                                .orElse(0L),
                        false,
                        null,
                        etapas.valesEsperandoBanco()),
                new CorteDetalleResponse.Etapas(
                        etapas.preparada(),
                        etapas.bancoListo(),
                        etapas.liquidacionesPorDecidir(),
                        etapas.liquidacionesPorRevisar(),
                        etapas.conciliada(),
                        etapas.valesEsperandoBanco()),
                corridas.delCorte(id).stream().map(CorridaController::resumen).toList());
    }

    @GetMapping("/api/v1/cortes")
    public List<CorteResponse> delBanco(@RequestParam("bancoId") long bancoId) {
        return cortes.delBanco(bancoId).stream().map(this::respuesta).toList();
    }

    private CorteResponse respuesta(CorteDeBanco corte) {
        Optional<UltimaDelCorte> ultima = corridas.ultimaDelCorte(corte.id());
        return new CorteResponse(
                corte.id(),
                corte.bancoId(),
                corte.fechaDesde(),
                corte.fechaHasta(),
                corte.estado(),
                ingesta.insumosDelCorte(corte.bancoId(), corte.id()).size(),
                ultima.map(UltimaDelCorte::id).orElse(null),
                ultima.map(UltimaDelCorte::estado).orElse(null));
    }
}
