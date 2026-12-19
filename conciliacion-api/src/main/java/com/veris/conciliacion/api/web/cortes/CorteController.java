package com.veris.conciliacion.api.web.cortes;

import com.veris.conciliacion.api.web.archivos.ArchivoRechazadoResponse;
import com.veris.conciliacion.api.web.comun.ErrorDeLaApi;
import com.veris.conciliacion.api.web.corridas.CorridaController;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService.EtapasDelCorte;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService.UltimaDelCorte;
import com.veris.conciliacion.batch.aplicacion.corte.CorteQueryService;
import com.veris.conciliacion.batch.aplicacion.corte.CorteQueryService.CorteDeBanco;
import com.veris.conciliacion.batch.aplicacion.errores.ErrorConciliacionQueryService;
import com.veris.conciliacion.batch.aplicacion.errores.SobranteQueryService;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService;
import com.veris.conciliacion.batch.aplicacion.voucher.LiquidacionQueryService;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService.FechasDeLosVales;
import java.util.List;
import java.util.Map;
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
    private final VoucherQueryService vouchers;
    private final SobranteQueryService sobrantes;

    public CorteController(
            CorteQueryService cortes,
            CorridaQueryService corridas,
            IngestaQueryService ingesta,
            ErrorConciliacionQueryService errores,
            LiquidacionQueryService liquidaciones,
            VoucherQueryService vouchers,
            SobranteQueryService sobrantes) {
        this.cortes = cortes;
        this.corridas = corridas;
        this.ingesta = ingesta;
        this.errores = errores;
        this.liquidaciones = liquidaciones;
        this.vouchers = vouchers;
        this.sobrantes = sobrantes;
    }

    /**
     * Un corte (OPA-073, SCR-006): sus liquidaciones, lo que falta para cerrarlo y todas sus corridas, de la más
     * reciente a la más antigua. Lo que falta se cuenta ahora, no en la última corrida: confirmar un cruce débil o
     * declarar un sobrante se ve sin otra corrida (AP-327).
     */
    @GetMapping("/api/v1/cortes/{id}")
    public CorteDetalleResponse corte(@PathVariable("id") long id) {
        CorteDeBanco corte = cortes.porId(id).orElseThrow(() -> ErrorDeLaApi.noEncontrado("No existe el corte " + id));
        EtapasDelCorte etapas = corridas.etapas(id);
        Optional<FechasDeLosVales> vales =
                Optional.ofNullable(vouchers.fechasPorCorte(List.of(id)).get(id));
        return new CorteDetalleResponse(
                corte.id(),
                corte.bancoId(),
                corte.fechaDesde(),
                corte.fechaHasta(),
                vales.map(FechasDeLosVales::desde).orElse(null),
                vales.map(FechasDeLosVales::hasta).orElse(null),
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
                        errores.montoAbiertosDelCorte(id).toString(),
                        vouchers.propuestasDebilesDelCorte(id),
                        sobrantes.sinExportarDelCorte(id),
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
                corridas.delCorte(id).stream().map(CorridaController::resumen).toList(),
                ArchivoRechazadoResponse.de(ingesta.rechazadosDelCorte(corte.bancoId(), id)));
    }

    @GetMapping("/api/v1/cortes")
    public List<CorteResponse> delBanco(@RequestParam("bancoId") long bancoId) {
        List<CorteDeBanco> delBanco = cortes.delBanco(bancoId);
        Map<Long, FechasDeLosVales> vales =
                vouchers.fechasPorCorte(delBanco.stream().map(CorteDeBanco::id).toList());
        return delBanco.stream()
                .map(corte -> respuesta(corte, Optional.ofNullable(vales.get(corte.id()))))
                .toList();
    }

    private CorteResponse respuesta(CorteDeBanco corte, Optional<FechasDeLosVales> vales) {
        Optional<UltimaDelCorte> ultima = corridas.ultimaDelCorte(corte.id());
        return new CorteResponse(
                corte.id(),
                corte.bancoId(),
                corte.fechaDesde(),
                corte.fechaHasta(),
                vales.map(FechasDeLosVales::desde).orElse(null),
                vales.map(FechasDeLosVales::hasta).orElse(null),
                corte.estado(),
                ingesta.insumosDelCorte(corte.bancoId(), corte.id()).size(),
                ultima.map(UltimaDelCorte::id).orElse(null),
                ultima.map(UltimaDelCorte::estado).orElse(null));
    }
}
