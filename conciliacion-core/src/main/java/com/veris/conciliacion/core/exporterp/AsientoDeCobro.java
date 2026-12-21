package com.veris.conciliacion.core.exporterp;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Optional;

/**
 * Lo fijo del asiento con que se registra el cobro de un corte ({@code contabilizacion.asiento_cobro}; AP-494): los
 * textos, las cuentas y los departamentos. Los importes y las fechas los pone quien lo genera.
 *
 * @param texto el de cada línea, con {@code {fecha}} donde va la del vale más reciente
 * @param textoDeError el de la línea de los vales sin conciliar
 * @param tipoDeContrapartida el segundo «TIPO DE CUENTA» de la plantilla, igual en todas las líneas
 * @param banco la de cada pago del banco
 * @param comision la que descontó el liquidador, sin las retenciones (AP-495)
 * @param sinImporte la última, que la plantilla lleva sin importe
 */
public record AsientoDeCobro(
        String texto,
        String textoDeError,
        String tipoDeContrapartida,
        Linea banco,
        Linea comision,
        Linea conciliados,
        Linea sinConciliar,
        Linea sinImporte) {

    private static final String FECHA = "{fecha}";
    private static final DateTimeFormatter FORMATO = DateTimeFormatter.ofPattern("dd-MM-uuuu");

    /** Lo fijo de una línea. {@code columnaJ} y {@code columnaK} no tienen título en la plantilla. */
    public record Linea(
            String tipoDeCuenta,
            String cuenta,
            String departamento,
            Optional<String> columnaJ,
            Optional<String> columnaK,
            Optional<String> tipoDeTransaccion) {}

    public String textoAl(LocalDate fecha) {
        return texto.replace(FECHA, FORMATO.format(fecha));
    }

    public String textoDeErrorAl(LocalDate fecha) {
        return textoDeError.replace(FECHA, FORMATO.format(fecha));
    }
}
