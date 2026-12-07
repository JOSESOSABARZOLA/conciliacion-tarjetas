package com.veris.conciliacion.batch.excel;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormat;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;

/**
 * Un libro {@code .xlsx} de salida para descargar desde el panel (OPA-020, OPA-023): hojas con una fila de encabezados.
 * Por omisión todas las celdas son texto, también los importes, que van con punto y dos decimales como en la API: así
 * nada pasa por {@code double}. Una hoja puede pedir que una columna se escriba como número (AP-286, D-L1): es la única
 * excepción a la regla de importes, porque Apache POI y el formato {@code .xlsx} solo guardan números como
 * {@code double}. Nunca se escribe una fórmula. Escribe por bloques, sin guardar todo el libro en memoria.
 */
public final class LibroDeSalida {

    /** Filas que se guardan en memoria mientras se escribe; las demás van al temporal de POI. */
    private static final int FILAS_EN_MEMORIA = 100;

    /** Ancho de las columnas, en caracteres. */
    private static final int ANCHO = 22;

    private static final int UNIDADES_POR_CARACTER = 256;

    /**
     * Las cifras significativas que un {@code double} conserva siempre: un número con más se escribe como texto para
     * no perder ni un centavo. Un importe del sistema, {@code NUMERIC(14,2)}, tiene como mucho 14.
     */
    static final int CIFRAS_EXACTAS = 15;

    private static final String FORMATO_IMPORTE = "#,##0.00";
    private static final String FORMATO_ENTERO = "0";

    /** Cómo se escribe una columna. */
    public enum TipoDeColumna {
        /** El texto tal cual. */
        TEXTO,
        /** Un importe, como número con dos decimales a la vista (AP-286, D-L1); si no es un número exacto, como texto. */
        IMPORTE,
        /** Un conteo, como número entero; si no es un entero, como texto. */
        ENTERO
    }

    /**
     * Una hoja del libro.
     *
     * @param filas cada fila con tantos valores como encabezados; un nulo es una celda vacía
     * @param tipos uno por encabezado
     */
    public record Hoja(String nombre, List<String> encabezados, List<List<String>> filas, List<TipoDeColumna> tipos) {

        public Hoja {
            tipos = List.copyOf(tipos);
            if (tipos.size() != encabezados.size()) {
                throw new IllegalArgumentException("La hoja " + nombre + " necesita un tipo por encabezado");
            }
        }

        /** Una hoja de solo texto. */
        public Hoja(String nombre, List<String> encabezados, List<List<String>> filas) {
            this(nombre, encabezados, filas, Collections.nCopies(encabezados.size(), TipoDeColumna.TEXTO));
        }
    }

    /** Los estilos del libro, creados una sola vez. */
    private record Estilos(CellStyle encabezado, CellStyle importe, CellStyle entero) {}

    private LibroDeSalida() {}

    public static void escribir(List<Hoja> hojas, OutputStream salida) throws IOException {
        try (SXSSFWorkbook libro = new SXSSFWorkbook(FILAS_EN_MEMORIA)) {
            Estilos estilos = estilos(libro);
            for (Hoja hoja : hojas) {
                Sheet pagina = libro.createSheet(hoja.nombre());
                for (int columna = 0; columna < hoja.encabezados().size(); columna++) {
                    pagina.setColumnWidth(columna, ANCHO * UNIDADES_POR_CARACTER);
                }
                encabezados(pagina, hoja.encabezados(), estilos.encabezado());
                for (int n = 0; n < hoja.filas().size(); n++) {
                    fila(pagina, n + 1, hoja.filas().get(n), hoja.tipos(), estilos);
                }
            }
            libro.write(salida);
        }
    }

    private static Estilos estilos(SXSSFWorkbook libro) {
        CellStyle encabezado = libro.createCellStyle();
        Font negrita = libro.createFont();
        negrita.setBold(true);
        encabezado.setFont(negrita);
        DataFormat formatos = libro.createDataFormat();
        CellStyle importe = libro.createCellStyle();
        importe.setDataFormat(formatos.getFormat(FORMATO_IMPORTE));
        CellStyle entero = libro.createCellStyle();
        entero.setDataFormat(formatos.getFormat(FORMATO_ENTERO));
        return new Estilos(encabezado, importe, entero);
    }

    private static void encabezados(Sheet pagina, List<String> encabezados, CellStyle estilo) {
        Row fila = pagina.createRow(0);
        for (int columna = 0; columna < encabezados.size(); columna++) {
            Cell celda = fila.createCell(columna);
            celda.setCellValue(encabezados.get(columna));
            celda.setCellStyle(estilo);
        }
    }

    private static void fila(
            Sheet pagina, int numero, List<String> valores, List<TipoDeColumna> tipos, Estilos estilos) {
        Row fila = pagina.createRow(numero);
        for (int columna = 0; columna < valores.size(); columna++) {
            String valor = valores.get(columna);
            if (valor == null) {
                continue;
            }
            Cell celda = fila.createCell(columna);
            TipoDeColumna tipo = columna < tipos.size() ? tipos.get(columna) : TipoDeColumna.TEXTO;
            switch (tipo) {
                case IMPORTE -> importe(celda, valor, estilos.importe());
                case ENTERO -> entero(celda, valor, estilos.entero());
                case TEXTO -> celda.setCellValue(valor);
            }
        }
    }

    /**
     * La única conversión a {@code double} de un importe en el sistema (D-L1): el {@code BigDecimal} se calcula y se
     * comprueba antes; aquí solo se entrega a la celda. Con 15 cifras o menos, Excel muestra exactamente los mismos
     * centavos. Lo que no es un número exacto se deja como texto, tal como llegó.
     */
    private static void importe(Cell celda, String valor, CellStyle estilo) {
        numeroExacto(valor)
                .ifPresentOrElse(
                        importe -> {
                            celda.setCellValue(importe.doubleValue());
                            celda.setCellStyle(estilo);
                        },
                        () -> celda.setCellValue(valor));
    }

    private static void entero(Cell celda, String valor, CellStyle estilo) {
        numeroExacto(valor)
                .filter(numero -> numero.stripTrailingZeros().scale() <= 0)
                .ifPresentOrElse(
                        numero -> {
                            celda.setCellValue(numero.doubleValue());
                            celda.setCellStyle(estilo);
                        },
                        () -> celda.setCellValue(valor));
    }

    /** El valor como número, si lo es y un {@code double} lo conserva exacto. */
    static Optional<BigDecimal> numeroExacto(String valor) {
        try {
            BigDecimal numero = new BigDecimal(valor.strip());
            return numero.precision() <= CIFRAS_EXACTAS ? Optional.of(numero) : Optional.empty();
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }
}
