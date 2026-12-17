package com.veris.conciliacion.batch.excel;

import com.veris.conciliacion.batch.excel.Diseno.Celda;
import com.veris.conciliacion.batch.excel.Diseno.Tinte;
import com.veris.conciliacion.batch.excel.Diseno.Titulo;
import com.veris.conciliacion.batch.excel.Diseno.Tono;
import com.veris.conciliacion.batch.excel.LibroDeSalida.ColorDeColumna;
import com.veris.conciliacion.batch.excel.LibroDeSalida.Hoja;
import com.veris.conciliacion.batch.excel.LibroDeSalida.TipoDeColumna;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.PageMargin;
import org.apache.poi.ss.usermodel.PrintSetup;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.streaming.SXSSFSheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;

/**
 * Escribe las hojas con {@link Diseno} de un libro. Cada estilo y cada letra se crean una sola vez por libro, porque Excel
 * admite 64.000 estilos como máximo: por eso una instancia sirve para todas las hojas del mismo libro.
 */
final class HojaConDiseno {

    private static final String LETRA = "Arial";
    private static final short TAMANO = 10;
    private static final short TAMANO_DEL_TITULO = 16;
    private static final int ALTO_DEL_TITULO = 28;
    private static final int ALTO_DEL_TOTAL = 22;
    private static final int FILAS_DEL_TITULO = 3;
    private static final int UNIDADES_POR_CARACTER = 256;
    private static final String BLANCO = "FFFFFF";
    private static final String LINEA_FINA = "D5DBE3";
    private static final String FORMATO_IMPORTE = "#,##0.00;[Red]-#,##0.00;\"–\"";
    private static final String FORMATO_ENTERO = "#,##0;[Red]-#,##0;\"–\"";
    private static final BigDecimal MARGEN = new BigDecimal("0.4");

    /**
     * Lo que distingue un estilo de otro.
     *
     * @param tinte nulo si la celda no tiene uno propio ni de su fila
     * @param color el de la columna; nulo si no lleva
     * @param marca nula si la celda no lleva el borde grueso a la izquierda
     */
    private record Clave(
            TipoDeColumna tipo,
            Tinte tinte,
            ColorDeColumna color,
            boolean negrita,
            boolean cebra,
            boolean centrada,
            boolean ajuste,
            boolean linea,
            boolean total,
            Tono marca) {}

    private record Letra(String color, boolean negrita, short tamano) {}

    private final SXSSFWorkbook libro;
    private final Map<Clave, XSSFCellStyle> estilos = new HashMap<>();
    private final Map<Letra, XSSFFont> letras = new HashMap<>();
    private XSSFCellStyle encabezado;

    HojaConDiseno(SXSSFWorkbook libro) {
        this.libro = libro;
    }

    void escribir(Hoja hoja, Diseno diseno) {
        SXSSFSheet pagina = libro.createSheet(hoja.nombre());
        int primera = diseno.titulo().isPresent() ? FILAS_DEL_TITULO : 0;
        for (int columna = 0; columna < hoja.encabezados().size(); columna++) {
            pagina.setColumnWidth(columna, diseno.ancho(hoja.encabezados().get(columna)) * UNIDADES_POR_CARACTER);
        }
        pagina.createFreezePane(diseno.columnasFijas(), primera + 1);
        pagina.setDisplayGridlines(diseno.cuadricula());
        libro.getXSSFWorkbook().getSheet(hoja.nombre()).setTabColor(color(diseno.colorDePestana()));
        imprimir(pagina, diseno, primera);

        diseno.titulo().ifPresent(titulo -> titulo(pagina, titulo));
        encabezados(pagina, hoja.encabezados(), diseno, primera);
        filas(pagina, hoja, diseno, primera + 1);
        if (diseno.filtro()) {
            int datos = hoja.filas().size() - diseno.filasDeTotal().size();
            pagina.setAutoFilter(new CellRangeAddress(
                    primera, primera + datos, 0, hoja.encabezados().size() - 1));
        }
    }

    private static void imprimir(SXSSFSheet pagina, Diseno diseno, int encabezado) {
        PrintSetup impresion = pagina.getPrintSetup();
        impresion.setLandscape(!diseno.vertical());
        impresion.setFitWidth((short) 1);
        impresion.setFitHeight((short) 0);
        pagina.setFitToPage(true);
        pagina.setHorizontallyCenter(true);
        pagina.setMargin(PageMargin.LEFT, MARGEN.doubleValue());
        pagina.setMargin(PageMargin.RIGHT, MARGEN.doubleValue());
        pagina.setRepeatingRows(new CellRangeAddress(encabezado, encabezado, -1, -1));
    }

    private void titulo(SXSSFSheet pagina, Titulo titulo) {
        Row fila = pagina.createRow(0);
        fila.setHeightInPoints(ALTO_DEL_TITULO);
        texto(fila.createCell(0), titulo.titulo(), new Letra(Diseno.AZUL_OSCURO, true, TAMANO_DEL_TITULO));
        texto(pagina.createRow(1).createCell(0), titulo.subtitulo(), new Letra(Diseno.GRIS, false, TAMANO));
    }

    private void texto(Cell celda, String valor, Letra letra) {
        XSSFCellStyle estilo = nuevo(letra);
        celda.setCellValue(valor);
        celda.setCellStyle(estilo);
    }

    private void encabezados(SXSSFSheet pagina, List<String> encabezados, Diseno diseno, int numero) {
        if (encabezado == null) {
            encabezado = nuevo(new Letra(BLANCO, true, TAMANO));
            encabezado.setAlignment(HorizontalAlignment.CENTER);
            encabezado.setWrapText(true);
            rellenar(encabezado, Diseno.AZUL_OSCURO);
            encabezado.setBorderBottom(BorderStyle.MEDIUM);
            encabezado.setBottomBorderColor(color(Diseno.AZUL));
        }
        Row fila = pagina.createRow(numero);
        fila.setHeightInPoints(diseno.altoEncabezado());
        for (int columna = 0; columna < encabezados.size(); columna++) {
            Cell celda = fila.createCell(columna);
            celda.setCellValue(encabezados.get(columna));
            celda.setCellStyle(encabezado);
        }
    }

    private void filas(SXSSFSheet pagina, Hoja hoja, Diseno diseno, int primera) {
        int columnas = hoja.encabezados().size();
        // Casi todas las celdas solo dependen de su columna y de la cebra: sus estilos se buscan una vez por hoja
        XSSFCellStyle[][] comunes = new XSSFCellStyle[2][columnas];
        for (int columna = 0; columna < columnas; columna++) {
            comunes[0][columna] = estilo(clave(hoja, diseno, columna, null, false, false, null));
            comunes[1][columna] = estilo(clave(hoja, diseno, columna, null, true, false, null));
        }
        for (int n = 0; n < hoja.filas().size(); n++) {
            int numero = primera + n;
            boolean total = diseno.filasDeTotal().contains(n);
            // Las filas pares de Excel, que cuenta desde 1
            boolean cebra = diseno.cebra() && !total && numero % 2 != 0;
            Tinte deLaFila = diseno.tintesDeFila().get(n);
            Row fila = pagina.createRow(numero);
            if (total) {
                fila.setHeightInPoints(ALTO_DEL_TOTAL);
            }
            List<String> valores = hoja.filas().get(n);
            for (int columna = 0; columna < columnas; columna++) {
                Tinte tinte = diseno.tintesDeCelda().getOrDefault(new Celda(n, columna), deLaFila);
                Tono marca = columna == 0 ? diseno.marcas().get(n) : null;
                XSSFCellStyle estilo = tinte == null && marca == null && !total
                        ? comunes[cebra ? 1 : 0][columna]
                        : estilo(clave(hoja, diseno, columna, tinte, cebra, total, marca));
                Cell celda = fila.createCell(columna);
                celda.setCellStyle(estilo);
                LibroDeSalida.valor(
                        celda,
                        columna < valores.size() ? valores.get(columna) : null,
                        hoja.tipos().get(columna),
                        estilo);
            }
        }
    }

    private static Clave clave(
            Hoja hoja, Diseno diseno, int columna, Tinte tinte, boolean cebra, boolean total, Tono marca) {
        String nombre = hoja.encabezados().get(columna);
        return new Clave(
                hoja.tipos().get(columna),
                tinte,
                hoja.colores().get(nombre),
                diseno.enNegrita().contains(nombre),
                cebra,
                diseno.centradas().contains(nombre) && !(total && columna == 0 && diseno.totalALaIzquierda()),
                diseno.conAjuste().contains(nombre),
                diseno.lineas(),
                total,
                marca);
    }

    private XSSFCellStyle estilo(Clave clave) {
        return estilos.computeIfAbsent(clave, this::crear);
    }

    private XSSFCellStyle crear(Clave clave) {
        Tinte tinte = clave.tinte();
        XSSFCellStyle estilo = nuevo(new Letra(
                tinte == null ? Diseno.AZUL_OSCURO : tinte.tono().texto(),
                clave.negrita() || clave.total() || tinte != null && tinte.negrita(),
                TAMANO));
        switch (clave.tipo()) {
            case IMPORTE -> estilo.setDataFormat(libro.createDataFormat().getFormat(FORMATO_IMPORTE));
            case ENTERO -> estilo.setDataFormat(libro.createDataFormat().getFormat(FORMATO_ENTERO));
            case FECHA -> estilo.setDataFormat(libro.createDataFormat().getFormat(LibroDeSalida.FORMATO_FECHA));
            case TEXTO -> {
                // Sin formato: el texto tal cual
            }
        }
        if (clave.centrada()) {
            estilo.setAlignment(HorizontalAlignment.CENTER);
        }
        if (clave.ajuste()) {
            estilo.setWrapText(true);
            estilo.setVerticalAlignment(VerticalAlignment.TOP);
        }
        fondo(estilo, clave);
        if (clave.linea()) {
            estilo.setBorderBottom(BorderStyle.THIN);
            estilo.setBottomBorderColor(color(LINEA_FINA));
        }
        if (clave.total()) {
            estilo.setBorderTop(BorderStyle.THIN);
            estilo.setTopBorderColor(color(Diseno.AZUL_OSCURO));
            estilo.setBorderBottom(BorderStyle.DOUBLE);
            estilo.setBottomBorderColor(color(Diseno.AZUL_OSCURO));
        }
        if (clave.marca() != null) {
            estilo.setBorderLeft(BorderStyle.THICK);
            estilo.setLeftBorderColor(color(clave.marca().texto()));
        }
        return estilo;
    }

    /** Por este orden: el del tinte, el del total, la cebra y el color de la columna. */
    private static void fondo(XSSFCellStyle estilo, Clave clave) {
        Tinte tinte = clave.tinte();
        if (tinte != null && !tinte.soloTexto()) {
            if (tinte.tono().fondo() != null) {
                rellenar(estilo, tinte.tono().fondo());
            }
        } else if (clave.total()) {
            rellenar(estilo, Diseno.AZUL_CLARO);
        } else if (clave.cebra()) {
            rellenar(estilo, Diseno.GRIS_CLARO);
        } else if (clave.color() != null) {
            estilo.setFillForegroundColor(clave.color().fondo().getIndex());
            estilo.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        }
    }

    private XSSFCellStyle nuevo(Letra letra) {
        XSSFCellStyle estilo = (XSSFCellStyle) libro.createCellStyle();
        estilo.setFont(letras.computeIfAbsent(letra, this::crear));
        estilo.setVerticalAlignment(VerticalAlignment.CENTER);
        return estilo;
    }

    private XSSFFont crear(Letra letra) {
        XSSFFont fuente = (XSSFFont) libro.createFont();
        fuente.setFontName(LETRA);
        fuente.setFontHeightInPoints(letra.tamano());
        fuente.setBold(letra.negrita());
        fuente.setColor(color(letra.color()));
        return fuente;
    }

    private static void rellenar(XSSFCellStyle estilo, String fondo) {
        estilo.setFillForegroundColor(color(fondo));
        estilo.setFillPattern(FillPatternType.SOLID_FOREGROUND);
    }

    /** Con su opacidad, porque el formato pide cuatro bytes por color. */
    private static XSSFColor color(String rgb) {
        return new XSSFColor(HexFormat.of().parseHex("FF" + rgb), null);
    }
}
