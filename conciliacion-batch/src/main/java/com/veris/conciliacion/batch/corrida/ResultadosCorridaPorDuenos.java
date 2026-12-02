package com.veris.conciliacion.batch.corrida;

import com.veris.conciliacion.batch.aplicacion.calculo.CalculoService;
import com.veris.conciliacion.batch.aplicacion.calculo.CalculoService.CalculosDeCorrida;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService.CorridaSellada;
import com.veris.conciliacion.batch.aplicacion.cruce.CruceQueryService;
import com.veris.conciliacion.batch.aplicacion.cruce.CruceService;
import com.veris.conciliacion.batch.aplicacion.errores.ErrorConciliacionService;
import com.veris.conciliacion.batch.aplicacion.errores.ErrorConciliacionService.CruceDelVale;
import com.veris.conciliacion.batch.aplicacion.errores.ErrorConciliacionService.ErrorDeCorrida;
import com.veris.conciliacion.batch.aplicacion.voucher.EstadoVoucherService;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService.VoucherDeCorrida;
import com.veris.conciliacion.core.matching.ErrorDelVoucher;
import com.veris.conciliacion.core.matching.MotivoDeError;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.Conciliado;
import com.veris.conciliacion.core.puertos.ResultadosCorrida;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * El puerto "Resultados de la corrida" (COMPONENT_CATALOG §6.2): reparte cada bloque entre los servicios dueños de
 * cada tabla, en la transacción del bloque que abre el paso, y no escribe nada por su cuenta (DEC-057).
 */
@Component
public class ResultadosCorridaPorDuenos implements ResultadosCorrida {

    private final CorridaQueryService corridas;
    private final CruceService cruces;
    private final ErrorConciliacionService errores;
    private final CalculoService calculos;
    private final EstadoVoucherService estados;
    private final VoucherQueryService vouchers;
    private final CruceQueryService consultasDeCruces;

    public ResultadosCorridaPorDuenos(
            CorridaQueryService corridas,
            CruceService cruces,
            ErrorConciliacionService errores,
            CalculoService calculos,
            EstadoVoucherService estados,
            VoucherQueryService vouchers,
            CruceQueryService consultasDeCruces) {
        this.corridas = corridas;
        this.cruces = cruces;
        this.errores = errores;
        this.calculos = calculos;
        this.estados = estados;
        this.vouchers = vouchers;
        this.consultasDeCruces = consultasDeCruces;
    }

    @Override
    public void apartarRechazos(long corridaId, List<Long> bloque) {
        estados.rechazar(bloque);
    }

    @Override
    public void conciliar(long corridaId, List<Conciliado> bloque) {
        CorridaSellada corrida = corridas.sellada(corridaId);
        String regla = corrida.pack()
                .pack()
                .nivelExacto()
                .orElseThrow(() -> new IllegalStateException("El pack de la corrida no tiene nivel exacto"));
        cruces.registrarExactos(corridaId, corrida.pack().bankPackId(), regla, bloque);
        estados.conciliar(bloque.stream().map(Conciliado::voucherId).toList());
    }

    @Override
    public void registrarCalculos(long corridaId, List<CalculosDeUnVoucher> bloque) {
        Map<Long, VoucherDeCorrida> porId =
                porId(bloque.stream().map(CalculosDeUnVoucher::voucherId).toList());
        calculos.registrar(
                corridaId,
                corridas.sellada(corridaId).pack().bankPackId(),
                bloque.stream()
                        .map(delVoucher -> new CalculosDeCorrida(
                                delVoucher.voucherId(),
                                porId.get(delVoucher.voucherId()).liquidacionId(),
                                delVoucher.calculos()))
                        .toList());
    }

    @Override
    public void registrarErrores(long corridaId, List<ErrorDelVoucher> bloque) {
        Map<Long, VoucherDeCorrida> porId =
                porId(bloque.stream().map(ErrorDelVoucher::voucherId).toList());
        errores.registrar(
                corridaId,
                bloque.stream()
                        .map(error -> {
                            VoucherDeCorrida voucher = porId.get(error.voucherId());
                            return new ErrorDeCorrida(error, voucher.liquidacionId(), voucher.corteId());
                        })
                        .toList());
        // Un rechazo del liquidador sigue rechazado; los demás quedan sin cuadrar (EST-02)
        estados.noCuadrar(bloque.stream()
                .filter(error -> error.motivo() != MotivoDeError.RECHAZO_BANCO)
                .map(ErrorDelVoucher::voucherId)
                .toList());
    }

    @Override
    public void conciliarErrores(long corridaId, List<Conciliado> bloque) {
        CorridaSellada corrida = corridas.sellada(corridaId);
        String regla = corrida.pack()
                .pack()
                .nivelExacto()
                .orElseThrow(() -> new IllegalStateException("El pack de la corrida no tiene nivel exacto"));
        List<Long> vales = bloque.stream().map(Conciliado::voucherId).toList();
        cruces.registrarExactos(corridaId, corrida.pack().bankPackId(), regla, bloque);
        estados.conciliarErrores(vales);
        Map<Long, Long> cruceDelVale = consultasDeCruces.cruceDeCadaVoucher(vales);
        errores.resolverPorCruce(
                vales.stream()
                        .filter(cruceDelVale::containsKey)
                        .map(vale -> new CruceDelVale(vale, cruceDelVale.get(vale)))
                        .toList(),
                corrida.creadaPor());
    }

    @Override
    public void reabrirErrores(long corridaId, List<ErrorDelVoucher> bloque) {
        errores.reabrir(bloque);
    }

    private Map<Long, VoucherDeCorrida> porId(List<Long> ids) {
        return vouchers.porIds(ids).stream().collect(Collectors.toMap(VoucherDeCorrida::id, Function.identity()));
    }
}
