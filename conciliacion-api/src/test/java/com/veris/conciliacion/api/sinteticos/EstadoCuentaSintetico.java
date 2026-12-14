package com.veris.conciliacion.api.sinteticos;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/**
 * El estado de cuenta sintético del banco receptor de una entrega de Diners, con el layout del pack común
 * (AP-226): la primera liquidación tiene su acreditación exacta, la segunda una con un centavo de más, la tercera dos
 * acreditaciones con sus mismos dígitos, y las demás ninguna. Lleva además un crédito de Diners cuya liquidación no es
 * del corte, y dos movimientos que no son de Diners (una comisión y una transferencia con el mismo código que los
 * créditos de Diners), que el layout excluye (PM-01). Como el real, todas las celdas son texto y trae `Saldo` (AP-260).
 * El formato real está por confirmar (Q-98): pendiente de validar con real.
 */
final class EstadoCuentaSintetico {

    static final List<String> CABECERA =
            List.of("Fecha", "Codigo", "Concepto", "Tipo", "Documento", "Oficina", "Monto", "Saldo");

    private static final String HOJA = "MOVIMIENTOS-SINTETICO";
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/uuuu");
    private static final BigDecimal UN_CENTAVO = new BigDecimal("0.01");
    private static final BigDecimal COMISION_BANCARIA = new BigDecimal("3.50");
    private static final BigDecimal TRANSFERENCIA = new BigDecimal("150.00");
    private static final BigDecimal SIN_LIQUIDACION_DEL_CORTE = new BigDecimal("75.25");
    private static final String CODIGO_DE_CREDITO = "001045";
    private static final String SALDO = "0.00";

    private EstadoCuentaSintetico() {}

    /** Qué trae el estado de cuenta para una liquidación y qué se espera al cruzarlo, para el manifiesto (AP-233). */
    record CasoDelEstadoDeCuenta(
            String liquidacion, BigDecimal valorDepositado, String enElEstadoDeCuenta, String esperado) {}

    /** Los casos de cada liquidación, en el mismo orden con que {@link #escribir} arma las filas. */
    static List<CasoDelEstadoDeCuenta> casos(EscenarioDiners escenario) {
        List<CasoDelEstadoDeCuenta> casos = new ArrayList<>();
        int orden = 0;
        for (Map.Entry<String, BigDecimal> liquidacion :
                depositadoPorLiquidacion(escenario).entrySet()) {
            String[] caso = switch (orden) {
                case 0 ->
                    new String[] {"Una acreditación por el valor depositado", "Propuesta: se confirma o se rechaza"};
                case 1 ->
                    new String[] {
                        "Una acreditación con un centavo de más",
                        "Propuesta en amarillo: se acepta con su justificación o se rechaza (tolerancia cero, AP-277)"
                    };
                case 2 -> new String[] {"Dos acreditaciones con sus mismos 5 dígitos", "Colisión"};
                default ->
                    new String[] {
                        "Ninguna",
                        "Sin acreditación, o pendiente legítimo si el corte cae el último día del mes (DIN-18)"
                    };
            };
            casos.add(new CasoDelEstadoDeCuenta(liquidacion.getKey(), liquidacion.getValue(), caso[0], caso[1]));
            orden++;
        }
        return casos;
    }

    /**
     * Lo que el liquidador deposita por cada liquidación del escenario (DIN-15): el valor a pagar de sus vales sin
     * rechazados, menos sus retenciones de IVA y de renta.
     */
    static Map<String, BigDecimal> depositadoPorLiquidacion(EscenarioDiners escenario) {
        Map<String, BigDecimal> valores = new LinkedHashMap<>();
        for (ValeSintetico vale : escenario.vales()) {
            BigDecimal valor = vale.rechazado()
                    ? BigDecimal.ZERO
                    : vale.valorPago().subtract(vale.retencionIva()).subtract(vale.retencionRenta());
            valores.merge(vale.liquidacion(), valor, BigDecimal::add);
        }
        return valores;
    }

    static byte[] escribir(EscenarioDiners escenario) {
        return escribir(escenario, UN_CENTAVO);
    }

    /**
     * El mismo estado de cuenta, pero la segunda liquidación también con su acreditación exacta: dos que cuadran al
     * centavo, para confirmarlas en bloque (AP-372).
     */
    static byte[] sinDiferencia(EscenarioDiners escenario) {
        return escribir(escenario, BigDecimal.ZERO);
    }

    private static byte[] escribir(EscenarioDiners escenario, BigDecimal deMasEnLaSegunda) {
        LocalDate pago = escenario.fechaDePago();
        List<List<Object>> filas = new ArrayList<>();
        int orden = 0;
        for (Map.Entry<String, BigDecimal> liquidacion :
                depositadoPorLiquidacion(escenario).entrySet()) {
            String concepto = "0000000" + orden + "-DINERS SINTETICO-N2-" + liquidacion.getKey();
            switch (orden) {
                case 0 -> filas.add(credito(pago, concepto, liquidacion.getValue(), orden));
                case 1 ->
                    filas.add(credito(pago, concepto, liquidacion.getValue().add(deMasEnLaSegunda), orden));
                case 2 -> {
                    filas.add(credito(pago, concepto, liquidacion.getValue(), orden));
                    filas.add(credito(pago.plusDays(1), concepto, liquidacion.getValue(), orden + 100));
                }
                default -> {
                    // Sin acreditación: no ha llegado su pago
                }
            }
            orden++;
        }
        filas.add(credito(pago, "00000099-DINERS SINTETICO-N2-00000099999", SIN_LIQUIDACION_DEL_CORTE, 99));
        filas.add(List.of(
                FECHA.format(pago),
                "002001",
                "COMISION BANCARIA SINTETICA",
                "D",
                "DOC-SINT-D",
                "MATRIZ",
                COMISION_BANCARIA,
                SALDO));
        filas.add(List.of(
                FECHA.format(pago),
                CODIGO_DE_CREDITO,
                "TRANSFERENCIA INTERNET SINTETICA",
                "C",
                "DOC-SINT-T",
                "MATRIZ",
                TRANSFERENCIA,
                SALDO));
        return libro(filas);
    }

    /**
     * Un segundo estado de cuenta en que el liquidador pagó la liquidación de la colisión (la tercera) en dos depósitos
     * que juntos suman su valor depositado, dos y tres días después del pago (AP-296). Solo esos dos créditos.
     */
    static byte[] pagoPartido(EscenarioDiners escenario) {
        LocalDate pago = escenario.fechaDePago();
        Map.Entry<String, BigDecimal> liquidacion = depositadoPorLiquidacion(escenario).entrySet().stream()
                .skip(2)
                .findFirst()
                .orElseThrow();
        String concepto = "00000002-DINERS SINTETICO-N2-" + liquidacion.getKey();
        BigDecimal primero = liquidacion.getValue().divide(BigDecimal.TWO, 2, RoundingMode.DOWN);
        return libro(List.of(
                credito(pago.plusDays(2), concepto, primero, 202),
                credito(pago.plusDays(3), concepto, liquidacion.getValue().subtract(primero), 302)));
    }

    private static List<Object> credito(LocalDate fecha, String concepto, BigDecimal monto, int orden) {
        return List.of(
                FECHA.format(fecha),
                CODIGO_DE_CREDITO,
                concepto,
                "C",
                "DOC-SINT-" + orden,
                "AGENCIA SINTETICA",
                monto,
                SALDO);
    }

    private static byte[] libro(List<List<Object>> filas) {
        try (XSSFWorkbook libro = LibroSintetico.nuevoXlsx()) {
            Sheet hoja = libro.createSheet(HOJA);
            Row titulos = hoja.createRow(0);
            for (int i = 0; i < CABECERA.size(); i++) {
                titulos.createCell(i).setCellValue(CABECERA.get(i));
            }
            for (List<Object> valores : filas) {
                Row fila = hoja.createRow(hoja.getPhysicalNumberOfRows());
                for (int i = 0; i < valores.size(); i++) {
                    Object valor = valores.get(i);
                    // Como en el estado de cuenta real, también el monto va en una celda de texto
                    String texto = valor instanceof BigDecimal importe ? importe.toPlainString() : (String) valor;
                    fila.createCell(i).setCellValue(texto);
                }
            }
            return LibroSintetico.bytes(libro);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
