package com.veris.conciliacion.batch.excel;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormat;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;

/**
 * Un libro {@code .xlsx} de salida para descargar desde el panel (OPA-020, OPA-023): hojas con una fila de encabezados.
 * Por omisión todas las celdas son texto, también los importes, que van con punto y dos decimales como en la API: así
 * nada pasa por {@code double}. Una hoja puede pedir que una columna se escriba como número (AP-286, D-L1): es la única
 * excepción a la regla de importes, porque Apache POI y el formato {@code .xlsx} solo guardan números como
 * {@code double}. Nunca se escribe una fórmula. Escribe por bloques, sin guardar todo el libro en memoria.
 *
 * <p>Los tres reportes de la pantalla del corte piden además una {@link Presentacion} para leerlos en Excel (AP-396). Los
 * demás libros no la piden y salen igual que siempre. El libro de cuadre lleva en cada hoja un {@link Diseno}.
 */
public final class LibroDeSalida {

    /** Filas que se guardan en memoria mientras se escribe; las demás van al temporal de POI. */
    private static final int FILAS_EN_MEMORIA = 100;

    /** Ancho de las columnas, en caracteres. */
    private static final int ANCHO = 22;

    private static final int UNIDADES_POR_CARACTER = 256;

    /** Los límites del ancho según el contenido, en caracteres, y lo que se suma para la flecha del filtro. */
    private static final int ANCHO_MINIMO = 10;

    private static final int ANCHO_MAXIMO = 70;
    private static final int HOLGURA = 4;

    private static final String TOTAL = "Total";

    /**
     * Las cifras significativas que un {@code double} conserva siempre: un número con más se escribe como texto para
     * no perder ni un centavo. Un importe del sistema, {@code NUMERIC(14,2)}, tiene como mucho 14.
     */
    static final int CIFRAS_EXACTAS = 15;

    private static final String FORMATO_IMPORTE = "#,##0.00";
    private static final String FORMATO_ENTERO = "0";

    static final String FORMATO_FECHA = "yyyy-mm-dd";

    /** Cómo se escribe una columna. */
    public enum TipoDeColumna {
        /** El texto tal cual. */
        TEXTO,
        /** Un importe, como número con dos decimales a la vista (AP-286, D-L1); si no es un número exacto, como texto. */
        IMPORTE,
        /** Un conteo, como número entero; si no es un entero, como texto. */
        ENTERO,
        /** Una fecha {@code AAAA-MM-DD}, como fecha de Excel (AP-401); si no lo es, como texto. */
        FECHA
    }

    /** Cómo se presenta una hoja (AP-396). Solo cambia la forma: los valores son los mismos. */
    public enum Presentacion {
        /** Encabezados en negrita y columnas del mismo ancho. */
        SIMPLE,
        /** Datos con su valor: encabezado fijo y con fondo, y cada columna con el ancho de su contenido. */
        FICHA,
        /** Una lista: como la ficha, con filtros en el encabezado. */
        LISTA,
        /**
         * Una lista con una última fila que suma cada columna de importes. Es un valor, no una fórmula, y queda fuera
         * del filtro para que al ordenar siga al final. Una lista vacía no la lleva.
         */
        LISTA_CON_TOTAL
    }

    /** El fondo de una columna entera, también en sus celdas vacías, para encontrarla de un vistazo (AP-398). */
    public enum ColorDeColumna {
        VERDE_CLARO(IndexedColors.LIGHT_GREEN),
        AMARILLO(IndexedColors.YELLOW),
        CELESTE(IndexedColors.PALE_BLUE);

        private final IndexedColors fondo;

        ColorDeColumna(IndexedColors fondo) {
            this.fondo = fondo;
        }

        IndexedColors fondo() {
            return fondo;
        }
    }

    /**
     * Una hoja del libro.
     *
     * @param filas cada fila con tantos valores como encabezados; un nulo es una celda vacía
     * @param tipos uno por encabezado
     * @param colores el color de las columnas que lo llevan, por su encabezado
     * @param diseno si lo lleva, decide toda la forma de la hoja y {@code presentacion} no se usa
     */
    public record Hoja(
            String nombre,
            List<String> encabezados,
            List<List<String>> filas,
            List<TipoDeColumna> tipos,
            Presentacion presentacion,
            Map<String, ColorDeColumna> colores,
            Optional<Diseno> diseno) {

        public Hoja {
            tipos = List.copyOf(tipos);
            colores = Map.copyOf(colores);
            if (tipos.size() != encabezados.size()) {
                throw new IllegalArgumentException("La hoja " + nombre + " necesita un tipo por encabezado");
            }
            if (!encabezados.containsAll(colores.keySet())) {
                throw new IllegalArgumentException("La hoja " + nombre + " da color a una columna que no tiene");
            }
        }

        /** Una hoja sin diseño. */
        public Hoja(
                String nombre,
                List<String> encabezados,
                List<List<String>> filas,
                List<TipoDeColumna> tipos,
                Presentacion presentacion,
                Map<String, ColorDeColumna> colores) {
            this(nombre, encabezados, filas, tipos, presentacion, colores, Optional.empty());
        }

        /** La misma hoja, con ese diseño. */
        public Hoja con(Diseno nuevo) {
            return new Hoja(nombre, encabezados, filas, tipos, presentacion, colores, Optional.of(nuevo));
        }

        /** Una hoja sin colores. */
        public Hoja(
                String nombre,
                List<String> encabezados,
                List<List<String>> filas,
                List<TipoDeColumna> tipos,
                Presentacion presentacion) {
            this(nombre, encabezados, filas, tipos, presentacion, Map.of());
        }

        /** Una hoja con la presentación de siempre. */
        public Hoja(String nombre, List<String> encabezados, List<List<String>> filas, List<TipoDeColumna> tipos) {
            this(nombre, encabezados, filas, tipos, Presentacion.SIMPLE);
        }

        /** Una hoja de solo texto. */
        public Hoja(String nombre, List<String> encabezados, List<List<String>> filas) {
            this(nombre, encabezados, filas, Collections.nCopies(encabezados.size(), TipoDeColumna.TEXTO));
        }
    }

    /** Los estilos del libro, creados una sola vez. */
    private record Estilos(
            CellStyle encabezado,
            CellStyle importe,
            CellStyle entero,
            CellStyle fecha,
            CellStyle encabezadoConFondo,
            CellStyle total,
            CellStyle importeTotal,
            Map<ColorDeColumna, EstilosDeColor> colores) {}

    /** Los estilos de una columna con color. */
    private record EstilosDeColor(
            CellStyle encabezado, CellStyle texto, CellStyle importe, CellStyle entero, CellStyle fecha) {}

    private LibroDeSalida() {}

    public static void escribir(List<Hoja> hojas, OutputStream salida) throws IOException {
        try (SXSSFWorkbook libro = new SXSSFWorkbook(FILAS_EN_MEMORIA)) {
            Estilos estilos = estilos(libro);
            HojaConDiseno conDiseno = new HojaConDiseno(libro);
            for (Hoja hoja : hojas) {
                if (hoja.diseno().isPresent()) {
                    conDiseno.escribir(hoja, hoja.diseno().get());
                    continue;
                }
                Sheet pagina = libro.createSheet(hoja.nombre());
                boolean simple = hoja.presentacion() == Presentacion.SIMPLE;
                List<String> totales = hoja.presentacion() == Presentacion.LISTA_CON_TOTAL ? totales(hoja) : List.of();
                for (int columna = 0; columna < hoja.encabezados().size(); columna++) {
                    int ancho = simple ? ANCHO : ancho(hoja, columna, totales);
                    pagina.setColumnWidth(columna, ancho * UNIDADES_POR_CARACTER);
                }
                if (!simple) {
                    pagina.createFreezePane(0, 1);
                }
                encabezados(pagina, hoja, simple ? estilos.encabezado() : estilos.encabezadoConFondo(), estilos);
                for (int n = 0; n < hoja.filas().size(); n++) {
                    fila(pagina, n + 1, hoja.filas().get(n), hoja, estilos);
                }
                if (hoja.presentacion() == Presentacion.LISTA || hoja.presentacion() == Presentacion.LISTA_CON_TOTAL) {
                    pagina.setAutoFilter(new CellRangeAddress(
                            0, hoja.filas().size(), 0, hoja.encabezados().size() - 1));
                }
                if (!totales.isEmpty()) {
                    total(pagina, hoja.filas().size() + 1, totales, estilos);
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
        CellStyle fecha = libro.createCellStyle();
        fecha.setDataFormat(formatos.getFormat(FORMATO_FECHA));
        CellStyle conFondo = libro.createCellStyle();
        conFondo.setFont(negrita);
        conFondo.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
        conFondo.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        CellStyle total = libro.createCellStyle();
        total.setFont(negrita);
        total.setBorderTop(BorderStyle.THIN);
        CellStyle importeTotal = libro.createCellStyle();
        importeTotal.cloneStyleFrom(total);
        importeTotal.setDataFormat(formatos.getFormat(FORMATO_IMPORTE));
        Map<ColorDeColumna, EstilosDeColor> colores = new EnumMap<>(ColorDeColumna.class);
        for (ColorDeColumna color : ColorDeColumna.values()) {
            colores.put(
                    color,
                    new EstilosDeColor(
                            pintado(libro, encabezado, color),
                            pintado(libro, libro.createCellStyle(), color),
                            pintado(libro, importe, color),
                            pintado(libro, entero, color),
                            pintado(libro, fecha, color)));
        }
        return new Estilos(encabezado, importe, entero, fecha, conFondo, total, importeTotal, colores);
    }

    private static CellStyle pintado(SXSSFWorkbook libro, CellStyle base, ColorDeColumna color) {
        CellStyle pintado = libro.createCellStyle();
        pintado.cloneStyleFrom(base);
        pintado.setFillForegroundColor(color.fondo.getIndex());
        pintado.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        return pintado;
    }

    /**
     * La última fila de la lista: la suma exacta de cada columna de importes con lo que se escribe en ella, sin contar
     * las celdas vacías. Si un valor no es un número, esa columna no lleva total. Vacía si la lista no tiene filas.
     */
    private static List<String> totales(Hoja hoja) {
        if (hoja.filas().isEmpty()) {
            return List.of();
        }
        List<String> totales = new ArrayList<>();
        for (int columna = 0; columna < hoja.encabezados().size(); columna++) {
            totales.add(hoja.tipos().get(columna) == TipoDeColumna.IMPORTE ? suma(hoja.filas(), columna) : null);
        }
        if (totales.getFirst() == null) {
            totales.set(0, TOTAL);
        }
        return totales;
    }

    private static String suma(List<List<String>> filas, int columna) {
        BigDecimal suma = BigDecimal.ZERO;
        boolean hay = false;
        for (List<String> fila : filas) {
            String valor = fila.get(columna);
            if (valor == null) {
                continue;
            }
            Optional<BigDecimal> numero = numeroExacto(valor);
            if (numero.isEmpty()) {
                return null;
            }
            suma = suma.add(numero.get());
            hay = true;
        }
        return hay ? suma.toPlainString() : null;
    }

    private static void total(Sheet pagina, int numero, List<String> totales, Estilos estilos) {
        Row fila = pagina.createRow(numero);
        for (int columna = 0; columna < totales.size(); columna++) {
            Cell celda = fila.createCell(columna);
            celda.setCellStyle(estilos.total());
            String valor = totales.get(columna);
            if (valor == null) {
                continue;
            }
            if (TOTAL.equals(valor)) {
                celda.setCellValue(valor);
            } else {
                importe(celda, valor, estilos.importeTotal());
            }
        }
    }

    /** Lo que ocupa el texto más largo de la columna, entre el mínimo y el máximo. */
    private static int ancho(Hoja hoja, int columna, List<String> totales) {
        boolean importe = hoja.tipos().get(columna) == TipoDeColumna.IMPORTE;
        int largo = hoja.encabezados().get(columna).length();
        for (List<String> fila : hoja.filas()) {
            largo = Math.max(largo, columna < fila.size() ? largo(fila.get(columna), importe) : 0);
        }
        if (!totales.isEmpty()) {
            largo = Math.max(largo, largo(totales.get(columna), importe));
        }
        return Math.clamp(largo + HOLGURA, ANCHO_MINIMO, ANCHO_MAXIMO);
    }

    /** Un importe se ve con separador de miles, uno por cada tres cifras. */
    private static int largo(String valor, boolean importe) {
        if (valor == null) {
            return 0;
        }
        return importe ? valor.length() + valor.length() / 3 : valor.length();
    }

    private static void encabezados(Sheet pagina, Hoja hoja, CellStyle estilo, Estilos estilos) {
        Row fila = pagina.createRow(0);
        for (int columna = 0; columna < hoja.encabezados().size(); columna++) {
            String encabezado = hoja.encabezados().get(columna);
            ColorDeColumna color = hoja.colores().get(encabezado);
            Cell celda = fila.createCell(columna);
            celda.setCellValue(encabezado);
            celda.setCellStyle(
                    color == null ? estilo : estilos.colores().get(color).encabezado());
        }
    }

    private static void fila(Sheet pagina, int numero, List<String> valores, Hoja hoja, Estilos estilos) {
        Row fila = pagina.createRow(numero);
        for (int columna = 0; columna < valores.size(); columna++) {
            String valor = valores.get(columna);
            EstilosDeColor color = columna < hoja.encabezados().size()
                    ? estilos.colores()
                            .get(hoja.colores().get(hoja.encabezados().get(columna)))
                    : null;
            if (valor == null && color == null) {
                continue;
            }
            Cell celda = fila.createCell(columna);
            if (color != null) {
                celda.setCellStyle(color.texto());
            }
            if (valor == null) {
                continue;
            }
            TipoDeColumna tipo = columna < hoja.tipos().size() ? hoja.tipos().get(columna) : TipoDeColumna.TEXTO;
            switch (tipo) {
                case IMPORTE -> importe(celda, valor, color == null ? estilos.importe() : color.importe());
                case ENTERO -> entero(celda, valor, color == null ? estilos.entero() : color.entero());
                case FECHA -> fecha(celda, valor, color == null ? estilos.fecha() : color.fecha());
                case TEXTO -> celda.setCellValue(valor);
            }
        }
    }

    /** El valor de una celda con su tipo; un nulo la deja vacía. Si es un número, la celda queda con ese estilo. */
    static void valor(Cell celda, String valor, TipoDeColumna tipo, CellStyle estilo) {
        if (valor == null) {
            return;
        }
        switch (tipo) {
            case IMPORTE -> importe(celda, valor, estilo);
            case ENTERO -> entero(celda, valor, estilo);
            case FECHA -> fecha(celda, valor, estilo);
            case TEXTO -> celda.setCellValue(valor);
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

    private static void fecha(Cell celda, String valor, CellStyle estilo) {
        try {
            celda.setCellValue(LocalDate.parse(valor.strip()));
            celda.setCellStyle(estilo);
        } catch (DateTimeParseException e) {
            celda.setCellValue(valor);
        }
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
