package com.veris.conciliacion.api.web.transacciones;

import com.veris.conciliacion.api.web.cruces.CrucePropuestoResponses.CuentaPorCobrarResponse;
import com.veris.conciliacion.api.web.errores.RastroDeErrorResponse;
import com.veris.conciliacion.api.web.errores.RastroDeErrorResponse.HechoDelRastro;
import com.veris.conciliacion.api.web.errores.RastroDeErrorResponse.OrigenDelVale;
import com.veris.conciliacion.batch.aplicacion.voucher.DetalleDeVoucherQueryService.Calculo;
import com.veris.conciliacion.batch.aplicacion.voucher.DetalleDeVoucherQueryService.Cruce;
import com.veris.conciliacion.batch.aplicacion.voucher.DetalleDeVoucherQueryService.Detalle;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/** El detalle de un voucher ({@code DetalleDeVoucher} del contrato 0.22.0-borrador; OPA-086; AP-302). */
public record DetalleDeVoucherResponse(
        ValeDelDetalle vale,
        OrigenDelVale origen,
        List<CambioDelVale> cambios,
        CruceDelVale cruce,
        List<CalculoDelVale> calculos,
        ErrorDelVale error,
        SobranteDelVale sobrante,
        String documentoDelErp,
        List<HechoDelRastro> historia) {

    /** La escala con que el contrato da la tasa: la de la columna (NUMERIC(7,4)). */
    private static final int ESCALA_DE_LA_TASA = 4;

    public record ValeDelDetalle(
            long transaccionId,
            long corteId,
            long bancoId,
            String liquidacion,
            String lote,
            String voucher,
            String autorizacion,
            String marca,
            LocalDate fecha,
            String valor,
            String estado,
            boolean esRechazo) {}

    public record CambioDelVale(String campo, String original, String transformado) {}

    public record CruceDelVale(
            long matchId,
            String tipo,
            String estado,
            String regla,
            Long corridaId,
            CuentaPorCobrarResponse cuentaPorCobrar,
            String diferenciaValor,
            String confirmadoPor,
            OffsetDateTime confirmadoAt,
            List<String> llaves,
            List<String> noCoinciden,
            String observacion) {}

    public record CalculoDelVale(
            String concepto,
            String base,
            String tasa,
            String valor,
            String regla,
            long corridaId,
            String packVersion) {}

    public record ErrorDelVale(long errorId, String estado, String motivo, String etiqueta) {}

    public record SobranteDelVale(long sobranteId, String estado, String valor) {}

    static DetalleDeVoucherResponse de(Detalle detalle) {
        var vale = detalle.vale();
        return new DetalleDeVoucherResponse(
                new ValeDelDetalle(
                        vale.transaccionId(),
                        vale.corteId(),
                        vale.bancoId(),
                        vale.liquidacion(),
                        vale.lote(),
                        vale.voucher(),
                        vale.autorizacion(),
                        vale.marca(),
                        vale.fecha(),
                        vale.valor().toString(),
                        vale.estado(),
                        vale.esRechazo()),
                RastroDeErrorResponse.origen(detalle.origen()),
                detalle.cambios().stream()
                        .map(cambio -> new CambioDelVale(cambio.campo(), cambio.original(), cambio.transformado()))
                        .toList(),
                detalle.cruce().map(DetalleDeVoucherResponse::cruce).orElse(null),
                detalle.calculos().stream()
                        .map(DetalleDeVoucherResponse::calculo)
                        .toList(),
                detalle.error()
                        .map(error ->
                                new ErrorDelVale(error.errorId(), error.estado(), error.motivo(), error.etiqueta()))
                        .orElse(null),
                detalle.sobrante()
                        .map(sobrante -> new SobranteDelVale(
                                sobrante.sobranteId(),
                                sobrante.estado(),
                                sobrante.valor().toString()))
                        .orElse(null),
                detalle.documentoDelErp().orElse(null),
                detalle.historia().stream().map(RastroDeErrorResponse::hecho).toList());
    }

    private static CruceDelVale cruce(Cruce cruce) {
        var cuenta = cruce.cuentaPorCobrar();
        return new CruceDelVale(
                cruce.matchId(),
                cruce.tipo(),
                cruce.estado(),
                cruce.regla(),
                cruce.corridaId().orElse(null),
                new CuentaPorCobrarResponse(
                        cuenta.partidaId(),
                        cuenta.lote(),
                        cuenta.voucher(),
                        cuenta.autorizacion(),
                        cuenta.fecha(),
                        cuenta.valor().toString(),
                        cuenta.asiento(),
                        cuenta.perfil()),
                cruce.diferenciaValor().toString(),
                cruce.confirmadoPor().orElse(null),
                cruce.confirmadoAt().orElse(null),
                cruce.llaves(),
                cruce.noCoinciden(),
                cruce.observacion().orElse(null));
    }

    private static CalculoDelVale calculo(Calculo calculo) {
        return new CalculoDelVale(
                calculo.concepto(),
                calculo.base().toString(),
                calculo.tasa().map(DetalleDeVoucherResponse::tasa).orElse(null),
                calculo.valor().toString(),
                calculo.regla(),
                calculo.corridaId(),
                calculo.packVersion());
    }

    private static String tasa(BigDecimal tasa) {
        return tasa.setScale(ESCALA_DE_LA_TASA, RoundingMode.UNNECESSARY).toPlainString();
    }
}
