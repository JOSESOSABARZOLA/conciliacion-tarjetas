package com.veris.conciliacion.core.matching;

import com.veris.conciliacion.core.matching.ResultadoDeCruce.Colision;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.Conciliado;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.DiferenciaDeValor;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.SinRegistro;
import java.util.List;
import java.util.Optional;

/**
 * Lo no cruzado de un vale, con su motivo del catálogo (HU-036; CA-036-01). El detalle no lleva datos del registro:
 * solo cifras y cuántos candidatos hubo.
 *
 * @param voucherId el vale
 * @param motivo el motivo, un código de {@code motivos_error}
 * @param detalle por qué, en una frase
 * @param candidatos las cuentas por cobrar candidatas, si las hubo
 */
public record ErrorDelVoucher(long voucherId, MotivoDeError motivo, String detalle, List<PartidaCandidata> candidatos) {

    public ErrorDelVoucher {
        candidatos = List.copyOf(candidatos);
    }

    /** El error de un resultado del cruce; un vale conciliado no tiene. */
    public static Optional<ErrorDelVoucher> de(ResultadoDeCruce resultado) {
        return switch (resultado) {
            case Conciliado conciliado -> Optional.empty();
            case SinRegistro sin ->
                Optional.of(new ErrorDelVoucher(
                        sin.voucherId(),
                        MotivoDeError.SIN_REGISTRO,
                        "Ninguna cuenta por cobrar de la carga sellada tiene sus llaves",
                        List.of()));
            case Colision colision ->
                Optional.of(new ErrorDelVoucher(
                        colision.voucherId(),
                        MotivoDeError.COLISION,
                        colision.candidatos().size() + " cuentas por cobrar con sus llaves, o una compartida con otro"
                                + " vale: lo decide una persona (RB-27)",
                        colision.candidatos()));
            case DiferenciaDeValor diferencia ->
                Optional.of(new ErrorDelVoucher(
                        diferencia.voucherId(),
                        MotivoDeError.DIF_VALOR_CENTAVOS,
                        "La cuenta por cobrar con sus llaves vale " + diferencia.diferencia()
                                + " más que el vale (provisional: G-24)",
                        List.of(diferencia.partida())));
        };
    }

    /** Un vale que rechazó el liquidador: no entra en el cruce (DEC-008 §2.4). */
    public static ErrorDelVoucher rechazo(long voucherId) {
        return new ErrorDelVoucher(
                voucherId, MotivoDeError.RECHAZO_BANCO, "Rechazado por el liquidador: no entra en el cruce", List.of());
    }
}
