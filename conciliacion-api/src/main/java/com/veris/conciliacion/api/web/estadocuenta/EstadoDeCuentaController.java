package com.veris.conciliacion.api.web.estadocuenta;

import com.veris.conciliacion.api.web.comun.ErrorDeLaApi;
import com.veris.conciliacion.api.web.comun.UsuarioAutenticado;
import com.veris.conciliacion.api.web.estadocuenta.EstadoDeCuentaResponses.ConfirmacionEnBloqueResponse;
import com.veris.conciliacion.api.web.estadocuenta.EstadoDeCuentaResponses.CreditosResponse;
import com.veris.conciliacion.api.web.estadocuenta.EstadoDeCuentaResponses.CreditosSinLiquidacionResponse;
import com.veris.conciliacion.api.web.estadocuenta.EstadoDeCuentaResponses.EstadoDeCuentaResponse;
import com.veris.conciliacion.api.web.estadocuenta.EstadoDeCuentaResponses.LiquidacionResponse;
import com.veris.conciliacion.api.web.estadocuenta.EstadoDeCuentaResponses.MovimientoResponse;
import com.veris.conciliacion.api.web.estadocuenta.EstadoDeCuentaResponses.OmitidoResponse;
import com.veris.conciliacion.api.web.estadocuenta.EstadoDeCuentaResponses.ResumenResponse;
import com.veris.conciliacion.api.web.estadocuenta.EstadoDeCuentaResponses.SemaforoResponse;
import com.veris.conciliacion.api.web.estadocuenta.EstadoDeCuentaResponses.SumasResponse;
import com.veris.conciliacion.api.web.estadocuenta.EstadoDeCuentaResponses.TotalesResponse;
import com.veris.conciliacion.batch.aplicacion.corte.CorteQueryService;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.FechaDePago;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.LineaDeLiquidacion;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.Resultado;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.Resumen;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.Semaforo;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.Totales;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.Vista;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaService;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaService.ConfirmacionEnBloque;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaService.DecisionDeAcreditacion;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaService.Tratado;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService.MovimientoBancario;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService.FechasDeLosVales;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService.SumasDeLiquidacion;
import com.veris.conciliacion.core.canonical.Money;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * La conciliación de las liquidaciones de un corte contra el estado de cuenta del banco receptor (SCR-011; RIP-03;
 * HU-041): cruzar, consultar, confirmar y rechazar (OPA-075 a OPA-078; AP-226), decidir el pago de una liquidación
 * con varias acreditaciones posibles (OPA-085; AP-296) y confirmar en bloque las que cuadran (OPA-087; AP-372).
 */
@RestController
public class EstadoDeCuentaController {

    private final EstadoDeCuentaQueryService consultas;
    private final EstadoDeCuentaService estadoDeCuenta;
    private final CorteQueryService cortes;
    private final VoucherQueryService vouchers;

    public EstadoDeCuentaController(
            EstadoDeCuentaQueryService consultas,
            EstadoDeCuentaService estadoDeCuenta,
            CorteQueryService cortes,
            VoucherQueryService vouchers) {
        this.consultas = consultas;
        this.estadoDeCuenta = estadoDeCuenta;
        this.cortes = cortes;
        this.vouchers = vouchers;
    }

    @PostMapping("/api/v1/cortes/{id}/estado-cuenta/cruzar")
    public ResumenResponse cruzar(@PathVariable("id") long corteId) {
        existe(corteId);
        return resumen(estadoDeCuenta.cruzar(corteId));
    }

    @GetMapping("/api/v1/cortes/{id}/estado-cuenta")
    public EstadoDeCuentaResponse vista(@PathVariable("id") long corteId) {
        Vista vista =
                consultas.vista(corteId).orElseThrow(() -> ErrorDeLaApi.noEncontrado("No existe el corte " + corteId));
        Map<Long, FechasDeLosVales> vales = fechasDeLosVales(vista.liquidaciones());
        return new EstadoDeCuentaResponse(
                resumen(vista.resumen()),
                vista.liquidaciones().stream()
                        .map(linea -> liquidacion(linea, vales))
                        .toList(),
                vista.sinLiquidacion().stream()
                        .map(EstadoDeCuentaController::movimiento)
                        .toList());
    }

    @PostMapping("/api/v1/cruces-bancarios/{id}/confirmar")
    public LiquidacionResponse confirmar(
            @PathVariable("id") long cruceId,
            @Valid @RequestBody(required = false) CruceConfirmarRequest peticion,
            @AuthenticationPrincipal UsuarioAutenticado usuario) {
        cruceExistente(cruceId);
        Optional<String> justificacion = Optional.ofNullable(peticion).map(CruceConfirmarRequest::justificacion);
        return lineaDe(estadoDeCuenta.confirmar(cruceId, justificacion, usuario.id()));
    }

    /** OPA-087 (AP-372): confirmar en bloque las que cuadran al centavo, todas o las elegidas. */
    @PostMapping("/api/v1/cortes/{id}/estado-cuenta/confirmar-exactos")
    public ConfirmacionEnBloqueResponse confirmarExactos(
            @PathVariable("id") long corteId,
            @Valid @RequestBody ConfirmarExactosRequest peticion,
            @AuthenticationPrincipal UsuarioAutenticado usuario) {
        existe(corteId);
        ConfirmacionEnBloque hecho = estadoDeCuenta.confirmarExactos(
                corteId, Optional.ofNullable(peticion.cruceIds()), peticion.revisado(), usuario.id());
        return new ConfirmacionEnBloqueResponse(
                hecho.confirmados(),
                hecho.omitidos().stream()
                        .map(omitido -> new OmitidoResponse(omitido.cruceId(), omitido.motivo()))
                        .toList(),
                resumen(hecho.resumen()));
    }

    @PostMapping("/api/v1/cruces-bancarios/{id}/rechazar")
    public LiquidacionResponse rechazar(
            @PathVariable("id") long cruceId,
            @Valid @RequestBody CruceRechazarRequest peticion,
            @AuthenticationPrincipal UsuarioAutenticado usuario) {
        cruceExistente(cruceId);
        return lineaDe(estadoDeCuenta.rechazar(cruceId, peticion.motivo().strip(), usuario.id()));
    }

    @PostMapping("/api/v1/liquidaciones/{id}/decidir-acreditacion")
    public LiquidacionResponse decidirAcreditacion(
            @PathVariable("id") long liquidacionId,
            @Valid @RequestBody AcreditacionDecidirRequest peticion,
            @AuthenticationPrincipal UsuarioAutenticado usuario) {
        if (!estadoDeCuenta.existeLiquidacion(liquidacionId)) {
            throw ErrorDeLaApi.noEncontrado("No existe la liquidación " + liquidacionId);
        }
        DecisionDeAcreditacion decision =
                DecisionDeAcreditacion.valueOf(peticion.decision().name());
        Optional<String> texto = Optional.ofNullable(
                decision == DecisionDeAcreditacion.ELEGIR ? peticion.justificacion() : peticion.motivo());
        List<Long> partidas = Optional.ofNullable(peticion.partidas()).orElse(List.of());
        return lineaDe(estadoDeCuenta.decidirAcreditacion(liquidacionId, decision, partidas, texto, usuario.id()));
    }

    private void existe(long corteId) {
        if (cortes.porId(corteId).isEmpty()) {
            throw ErrorDeLaApi.noEncontrado("No existe el corte " + corteId);
        }
    }

    private void cruceExistente(long cruceId) {
        if (!estadoDeCuenta.existe(cruceId)) {
            throw ErrorDeLaApi.noEncontrado("No existe el cruce bancario " + cruceId);
        }
    }

    private LiquidacionResponse lineaDe(Tratado tratado) {
        LineaDeLiquidacion tratada = consultas.vista(tratado.corteId()).orElseThrow().liquidaciones().stream()
                .filter(linea -> linea.liquidacionId() == tratado.liquidacionId())
                .findFirst()
                .orElseThrow();
        return liquidacion(tratada, fechasDeLosVales(List.of(tratada)));
    }

    /** Las fechas de los vales de cada liquidación, tal como constan en el archivo (AP-442). */
    private Map<Long, FechasDeLosVales> fechasDeLosVales(List<LineaDeLiquidacion> lineas) {
        return vouchers.fechasPorLiquidacion(
                lineas.stream().map(LineaDeLiquidacion::liquidacionId).toList());
    }

    private static ResumenResponse resumen(Resumen resumen) {
        Totales totales = resumen.totales();
        return new ResumenResponse(
                resumen.de(Resultado.PROPUESTA),
                resumen.de(Resultado.CONFIRMADA),
                resumen.de(Resultado.RECHAZADA),
                resumen.de(Resultado.POR_CRUZAR),
                resumen.de(Resultado.CON_DIFERENCIA),
                resumen.de(Resultado.COLISION),
                resumen.de(Resultado.SIN_ACREDITACION),
                resumen.de(Resultado.PENDIENTE_LEGITIMO),
                resumen.de(Resultado.CONFIRMADA_CON_DIFERENCIA),
                new SemaforoResponse(
                        resumen.de(Semaforo.VERDE),
                        resumen.de(Semaforo.AMARILLO),
                        resumen.de(Semaforo.ROJO),
                        resumen.de(Semaforo.GRIS)),
                new TotalesResponse(
                        totales.valorEsperado().toString(),
                        totales.acreditado().toString(),
                        totales.diferencia().toString(),
                        totales.cuadra(),
                        sumas(totales.sumas())),
                new CreditosSinLiquidacionResponse(
                        totales.creditosSinLiquidacion(),
                        totales.montoSinLiquidacion().toString()),
                resumen.bancoListo(),
                resumen.porDecidir(),
                resumen.porConfirmarExactos(),
                resumen.montoPorConfirmarExactos().toString());
    }

    private static SumasResponse sumas(SumasDeLiquidacion sumas) {
        return new SumasResponse(
                sumas.vales(),
                sumas.totalVale().toString(),
                sumas.comision().toString(),
                sumas.valorPago().toString(),
                sumas.retencionIva().toString(),
                sumas.retencionRenta().toString());
    }

    private static LiquidacionResponse liquidacion(LineaDeLiquidacion linea, Map<Long, FechasDeLosVales> vales) {
        Optional<FechaDePago> fechaDePago = linea.fechaDePago();
        Optional<FechasDeLosVales> suyas = Optional.ofNullable(vales.get(linea.liquidacionId()));
        return new LiquidacionResponse(
                linea.liquidacionId(),
                linea.numeroLiquidacion().orElse(null),
                linea.fechaCorte().orElse(null),
                suyas.map(FechasDeLosVales::desde).orElse(null),
                suyas.map(FechasDeLosVales::hasta).orElse(null),
                linea.valorEsperado().toString(),
                linea.acreditacion().map(EstadoDeCuentaController::movimiento).orElse(null),
                creditos(linea),
                linea.diferencia().map(Money::toString).orElse(null),
                linea.resultado().name(),
                linea.semaforo().name(),
                linea.cruceBancarioId().orElse(null),
                linea.fechaPagoReal().orElse(null),
                fechaDePago.map(FechaDePago::fecha).orElse(null),
                fechaDePago.map(fecha -> fecha.origen().name()).orElse(null),
                linea.numeroLiquidacion5d().orElse(null),
                sumas(linea.sumas()));
    }

    /** Sus créditos cuando son más de uno, con su suma y su diferencia, calculadas aquí y no en el panel (R-10). */
    private static CreditosResponse creditos(LineaDeLiquidacion linea) {
        if (linea.creditos().isEmpty()) {
            return null;
        }
        Money suma = Money.CERO;
        for (MovimientoBancario credito : linea.creditos()) {
            suma = suma.mas(credito.valor());
        }
        return new CreditosResponse(
                linea.creditos().stream()
                        .map(EstadoDeCuentaController::movimiento)
                        .toList(),
                suma.toString(),
                suma.menos(linea.valorEsperado()).toString());
    }

    private static MovimientoResponse movimiento(MovimientoBancario movimiento) {
        return new MovimientoResponse(
                movimiento.id(),
                movimiento.fecha(),
                movimiento.valor().toString(),
                movimiento.concepto(),
                movimiento.documento(),
                movimiento.liquidacion5d());
    }
}
