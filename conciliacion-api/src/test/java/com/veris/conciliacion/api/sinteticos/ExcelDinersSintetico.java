package com.veris.conciliacion.api.sinteticos;

import com.veris.conciliacion.core.pack.LayoutDelPack.CampoDelLayout;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

/**
 * Escribe un Excel 97-2003 sintético de la liquidación de Diners con la estructura de los reales (AP-187): una hoja,
 * la cabecera en la fila 1 con las columnas del layout en su orden, y bloques de cabecera (tipo 1), detalle (tipo 2) y
 * total (tipo 3). Las llaves, la fecha y los importes van en celdas numéricas, como en los reales; el resto, en texto.
 *
 * <p>Del registro de total consta que trae la suma del detalle en las tres columnas de importe (AP-009 §4.1), y de la
 * cabecera y el total, que su {@code EUOENU} es la fecha de pago y no la del vale (catálogo de formato del SFTP; AP-285):
 * es lo único que se rellena, con el tipo, la liquidación y el lote. Qué más llevan no consta; pendiente de validar con
 * real.
 */
final class ExcelDinersSintetico {

    /** Una celda: número o texto. */
    private sealed interface Celda {

        record Numero(BigDecimal valor) implements Celda {}

        record Texto(String valor) implements Celda {}
    }

    /** Opciones de una variante del archivo. */
    record Variante(boolean cabeceraRepetida, boolean totalDescuadrado) {

        static final Variante NORMAL = new Variante(false, false);
    }

    private static final DateTimeFormatter AAAAMMDD = DateTimeFormatter.BASIC_ISO_DATE;
    private static final Celda CERO = new Celda.Numero(BigDecimal.ZERO);
    private static final Celda VACIO = new Celda.Texto("");
    private static final BigDecimal UN_CENTAVO = new BigDecimal("0.01");
    private static final String TIPO_CABECERA = "1";
    private static final String TIPO_DETALLE = "2";
    private static final String TIPO_TOTAL = "3";
    private static final String ESTADO_PROCESADO = "1";
    private static final String ESTADO_RECHAZADO = "2";
    private static final String CAUSAL_SINTETICA = "1";
    private static final String PLAN_CORRIENTE = "1";
    private static final String PLAN_DIFERIDO = "3";
    private static final String MARCA_SIN_LOTE_PROPIO = "DINERS";

    /** El valor de cada columna en un registro de detalle, por su nombre en el archivo (AP-009 §4). */
    private static final Map<String, Function<ValeSintetico, Celda>> DETALLE = detalle();

    private ExcelDinersSintetico() {}

    static byte[] escribir(
            GrupoDiners grupo,
            List<CampoDelLayout> campos,
            List<ValeSintetico> vales,
            Variante variante,
            LocalDate fechaDePago) {
        try (HSSFWorkbook libro = LibroSintetico.nuevo();
                ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            Sheet hoja = libro.createSheet(grupo.hoja());
            filas(grupo, campos, vales, variante, fechaDePago, celdas -> escribirFila(hoja, celdas));
            libro.write(salida);
            return salida.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * La copia en texto que acompaña a cada Excel en la entrega real (AP-388, AP-389): las mismas filas, con las celdas
     * separadas por tabuladores. La aplicación no la procesa, pero cuenta para los límites del ZIP. El formato exacto de
     * la copia real no se usa: solo importa su tamaño.
     */
    static byte[] escribirTexto(
            GrupoDiners grupo,
            List<CampoDelLayout> campos,
            List<ValeSintetico> vales,
            Variante variante,
            LocalDate fechaDePago) {
        StringBuilder texto = new StringBuilder();
        filas(
                grupo,
                campos,
                vales,
                variante,
                fechaDePago,
                celdas -> texto.append(celdas.stream()
                                .map(ExcelDinersSintetico::comoTexto)
                                .collect(Collectors.joining("\t")))
                        .append("\r\n"));
        return texto.toString().getBytes(StandardCharsets.ISO_8859_1);
    }

    private static String comoTexto(Celda celda) {
        return switch (celda) {
            case Celda.Numero numero -> numero.valor().toPlainString();
            case Celda.Texto texto -> texto.valor();
        };
    }

    /** Las filas del archivo, en orden: la cabecera y, por cada bloque, su cabecera, su detalle y su total. */
    private static void filas(
            GrupoDiners grupo,
            List<CampoDelLayout> campos,
            List<ValeSintetico> vales,
            Variante variante,
            LocalDate fechaDePago,
            Consumer<List<Celda>> destino) {
        List<String> columnas = campos.stream().map(CampoDelLayout::origen).toList();
        destino.accept(columnas.stream().map(c -> (Celda) new Celda.Texto(c)).toList());
        Map<Integer, List<ValeSintetico>> bloques = new TreeMap<>();
        vales.stream()
                .filter(vale -> vale.grupo() == grupo)
                .forEach(vale -> bloques.computeIfAbsent(vale.bloque(), b -> new ArrayList<>())
                        .add(vale));
        boolean primero = true;
        for (List<ValeSintetico> bloque : bloques.values()) {
            if (!primero && variante.cabeceraRepetida()) {
                destino.accept(
                        columnas.stream().map(c -> (Celda) new Celda.Texto(c)).toList());
            }
            escribirBloque(destino, columnas, bloque, variante.totalDescuadrado() && primero, fechaDePago);
            primero = false;
        }
    }

    private static void escribirBloque(
            Consumer<List<Celda>> destino,
            List<String> columnas,
            List<ValeSintetico> bloque,
            boolean totalDescuadrado,
            LocalDate fechaDePago) {
        ValeSintetico primero = bloque.getFirst();
        Map<String, Celda> comunes = Map.of(
                "EUEJNR", numero(primero.liquidacion()),
                "EUNREC", numero(primero.lote()),
                "EUOENU", numero(fechaDePago.format(AAAAMMDD)));
        destino.accept(resumen(columnas, TIPO_CABECERA, comunes, Map.of()));
        for (ValeSintetico vale : bloque) {
            destino.accept(
                    columnas.stream().map(columna -> valor(columna, vale)).toList());
        }
        // Los rechazados están en el detalle, pero el total no los suma, como en las entregas reales (AP-406, AP-409)
        List<ValeSintetico> sumados =
                bloque.stream().filter(vale -> !vale.rechazado()).toList();
        BigDecimal total = suma(sumados, ValeSintetico::total);
        Map<String, Celda> importes = Map.of(
                "EUT7VL", new Celda.Numero(totalDescuadrado ? total.add(UN_CENTAVO) : total),
                "EUT8VL", new Celda.Numero(suma(sumados, ValeSintetico::comision)),
                "EUT9VL", new Celda.Numero(suma(sumados, ValeSintetico::valorPago)),
                "EUUAVL", new Celda.Numero(suma(sumados, ValeSintetico::retencionIva)),
                "EURETE", new Celda.Numero(suma(sumados, ValeSintetico::retencionRenta)));
        destino.accept(resumen(columnas, TIPO_TOTAL, comunes, importes));
    }

    /** Un registro de cabecera o de total: lo que no consta, en cero o vacío según el tipo de la columna. */
    private static List<Celda> resumen(
            List<String> columnas, String tipo, Map<String, Celda> comunes, Map<String, Celda> importes) {
        return columnas.stream()
                .map(columna -> {
                    if ("EUN5NU".equals(columna)) {
                        return numero(tipo);
                    }
                    if (comunes.containsKey(columna)) {
                        return comunes.get(columna);
                    }
                    if (importes.containsKey(columna)) {
                        return importes.get(columna);
                    }
                    return valor(columna, null);
                })
                .toList();
    }

    private static Celda valor(String columna, ValeSintetico vale) {
        Function<ValeSintetico, Celda> valor = DETALLE.get(columna);
        if (valor == null) {
            throw new IllegalStateException(
                    "El generador no sabe qué poner en la columna " + columna + " del layout de Diners");
        }
        return vale == null ? tipoDe(columna) : valor.apply(vale);
    }

    /** El tipo de celda de una columna, sin valor: para los registros de cabecera y de total. */
    private static Celda tipoDe(String columna) {
        return switch (columna) {
            case "EUPHXT", "EUCOMR", "EUFKXT", "EUWYXT", "EUWZXT", "EUW5XT", "EUTHXT", "EUAA20" -> VACIO;
            default -> CERO;
        };
    }

    private static Map<String, Function<ValeSintetico, Celda>> detalle() {
        Map<String, Function<ValeSintetico, Celda>> detalle = new TreeMap<>();
        detalle.put("EUN5NU", vale -> numero(TIPO_DETALLE));
        detalle.put("EUNUVA", vale -> numero(vale.voucher()));
        // Tarjeta enmascarada con un BIN que no es de ningún emisor: 999999
        detalle.put(
                "EUPHXT",
                vale -> new Celda.Texto("999999******" + vale.autorizacion().substring(2)));
        detalle.put("EUOENU", vale -> numero(vale.fechaVale().format(AAAAMMDD)));
        detalle.put("EUN8NU", vale -> numero(vale.cuotas() > 0 ? PLAN_DIFERIDO : PLAN_CORRIENTE));
        detalle.put("EUN9NU", vale -> numero(Integer.toString(vale.cuotas())));
        detalle.put("EUT7VL", vale -> new Celda.Numero(vale.total()));
        detalle.put("EUEJNR", vale -> numero(vale.liquidacion()));
        // Secuencial: distinto en cada fila (AP-009 §4, columna 9); basta con el voucher, que no se repite
        detalle.put("EUAGN1", vale -> numero(vale.voucher()));
        detalle.put("EUT8VL", vale -> new Celda.Numero(vale.comision()));
        detalle.put("EUT9VL", vale -> new Celda.Numero(vale.valorPago()));
        detalle.put("EUUAVL", vale -> new Celda.Numero(vale.retencionIva()));
        detalle.put("EURETE", vale -> new Celda.Numero(vale.retencionRenta()));
        detalle.put("EUOANU", vale -> numero(Integer.toString(vale.cuotas())));
        detalle.put("EUUBVL", vale -> new Celda.Numero(vale.total()));
        // La causal de rechazo, como en el catálogo de VERIS: cero si el vale no es rechazo (F2-02; PM-03)
        detalle.put("EUUCVL", vale -> vale.rechazado() ? numero(CAUSAL_SINTETICA) : CERO);
        detalle.put("EUCAU1", vale -> CERO);
        detalle.put("EUTVAL", vale -> numero(vale.rechazado() ? ESTADO_RECHAZADO : ESTADO_PROCESADO));
        detalle.put("EUNREC", vale -> numero(vale.lote()));
        // Cero en los de Diners e igual al lote en los demás (AP-009 §4, columna 20)
        detalle.put("EUNLOT", vale -> MARCA_SIN_LOTE_PROPIO.equals(vale.marca()) ? CERO : numero(vale.lote()));
        detalle.put("EUCOMR", vale -> new Celda.Texto("00" + vale.liquidacion()));
        // El posible nombre del titular (G-61, Q-58) va vacío: ningún dato personal, ni inventado
        detalle.put("EUFKXT", vale -> VACIO);
        detalle.put("EUJ6NB", vale -> numero(vale.autorizacion()));
        detalle.put("EUQLNU", vale -> CERO);
        detalle.put("EUQMNU", vale -> CERO);
        detalle.put("EUWYXT", vale -> new Celda.Texto("9".repeat(24)));
        detalle.put("EUWZXT", vale -> new Celda.Texto("9".repeat(9) + vale.lote()));
        detalle.put("EUW5XT", vale -> VACIO);
        detalle.put("EUTHXT", vale -> VACIO);
        detalle.put("EUNOVR", vale -> CERO);
        detalle.put("EUNPVR", vale -> CERO);
        detalle.put(
                "EUAA20",
                vale -> new Celda.Texto(
                        "999-999-" + "9".repeat(6) + vale.liquidacion().substring(2)));
        return Map.copyOf(detalle);
    }

    private static Celda numero(String digitos) {
        return new Celda.Numero(new BigDecimal(digitos));
    }

    private static BigDecimal suma(List<ValeSintetico> vales, Function<ValeSintetico, BigDecimal> importe) {
        return vales.stream().map(importe).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static void escribirFila(Sheet hoja, List<Celda> celdas) {
        Row fila = hoja.createRow(hoja.getPhysicalNumberOfRows());
        for (int i = 0; i < celdas.size(); i++) {
            Cell celda = fila.createCell(i);
            switch (celdas.get(i)) {
                // Excel guarda los números en coma flotante: el generador reproduce el formato real (AP-187) y el
                // lector los lee como texto, sin coma flotante (AP-188)
                case Celda.Numero numero -> celda.setCellValue(numero.valor().doubleValue());
                case Celda.Texto texto -> celda.setCellValue(texto.valor());
            }
        }
    }
}
