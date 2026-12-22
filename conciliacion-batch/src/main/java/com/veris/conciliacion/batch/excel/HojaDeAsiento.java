package com.veris.conciliacion.batch.excel;

import static com.veris.conciliacion.batch.excel.LibroDeSalida.TipoDeColumna.ENTERO;
import static com.veris.conciliacion.batch.excel.LibroDeSalida.TipoDeColumna.FECHA;
import static com.veris.conciliacion.batch.excel.LibroDeSalida.TipoDeColumna.IMPORTE;
import static com.veris.conciliacion.batch.excel.LibroDeSalida.TipoDeColumna.TEXTO;

import com.veris.conciliacion.batch.excel.LibroDeSalida.TipoDeColumna;
import java.io.IOException;
import java.io.OutputStream;
import java.util.List;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;

/**
 * El libro del asiento de cobro, con la forma de la plantilla de la analista (AP-494): los mismos títulos, también los
 * dos «TIPO DE CUENTA», las dos columnas sin título y la de la contrapartida oculta. Las cuentas y los documentos van
 * como texto, para que no pierdan sus ceros. Los totales son valores, no fórmulas. Una segunda hoja explica las sumas.
 */
public final class HojaDeAsiento {

    public static final String NOMBRE = "Asiento de cobro";
    public static final String RESUMEN = "Resumen";

    private record Columna(String titulo, TipoDeColumna tipo, int ancho) {}

    private static final List<Columna> COLUMNAS = List.of(
            new Columna("TEXTO DE LA TRANSACCIÓN", TEXTO, 62),
            new Columna("FECHA", FECHA, 15),
            new Columna("TIPO DE CUENTA", TEXTO, 17),
            new Columna("CUENTA", TEXTO, 20),
            new Columna("TIPO DE CUENTA", TEXTO, 17),
            new Columna("Cuenta de contrapartida", TEXTO, 24),
            new Columna("DÉBITO", IMPORTE, 17),
            new Columna("CRÉDITO", IMPORTE, 17),
            new Columna("DEPARTAMENTO", TEXTO, 17),
            new Columna("", TEXTO, 8),
            new Columna("", TEXTO, 8),
            new Columna("TIPO DE TRANSACCIÓN BANCARIA", TEXTO, 32),
            new Columna("referencia de pago ", TEXTO, 20),
            new Columna("PERFIL DE ASIENTO CONTABLE", TEXTO, 29));

    private static final List<Columna> COLUMNAS_DEL_RESUMEN = List.of(
            new Columna("Dato", TEXTO, 46),
            new Columna("Cantidad", ENTERO, 12),
            new Columna("Importe", IMPORTE, 17),
            new Columna("Detalle", TEXTO, 90));

    /** La plantilla trae oculta la cuenta de contrapartida, que va vacía. */
    private static final int CONTRAPARTIDA = 5;

    private static final int FILAS_EN_MEMORIA = 100;
    private static final int UNIDADES_POR_CARACTER = 256;
    /** El formato de fecha corta de Excel, que cada equipo muestra según su configuración regional. */
    private static final short FECHA_CORTA = 14;

    private static final String FORMATO_IMPORTE = "#,##0.00";

    private HojaDeAsiento() {}

    private record Estilos(CellStyle titulo, CellStyle importe, CellStyle entero, CellStyle fecha, CellStyle total) {}

    /**
     * @param lineas cada una con un valor por columna, en su orden; un nulo es una celda vacía
     * @param totales como las líneas: los que van debajo, en negrita
     * @param resumen cada fila con dato, cantidad, importe y detalle
     */
    public static void escribir(
            List<List<String>> lineas, List<List<String>> totales, List<List<String>> resumen, OutputStream salida)
            throws IOException {
        try (SXSSFWorkbook libro = new SXSSFWorkbook(FILAS_EN_MEMORIA)) {
            Estilos estilos = estilos(libro);
            Sheet asiento = hoja(libro, NOMBRE, COLUMNAS, lineas, estilos);
            asiento.setColumnHidden(CONTRAPARTIDA, true);
            for (int n = 0; n < totales.size(); n++) {
                Row fila = asiento.createRow(1 + lineas.size() + n);
                fila(fila, totales.get(n), COLUMNAS, estilos);
                for (Cell celda : fila) {
                    celda.setCellStyle(estilos.total());
                }
            }
            hoja(libro, RESUMEN, COLUMNAS_DEL_RESUMEN, resumen, estilos);
            libro.write(salida);
        }
    }

    private static Sheet hoja(
            SXSSFWorkbook libro, String nombre, List<Columna> columnas, List<List<String>> filas, Estilos estilos) {
        Sheet hoja = libro.createSheet(nombre);
        Row titulos = hoja.createRow(0);
        for (int n = 0; n < columnas.size(); n++) {
            hoja.setColumnWidth(n, columnas.get(n).ancho() * UNIDADES_POR_CARACTER);
            Cell titulo = titulos.createCell(n);
            titulo.setCellValue(columnas.get(n).titulo());
            titulo.setCellStyle(estilos.titulo());
        }
        for (int n = 0; n < filas.size(); n++) {
            fila(hoja.createRow(n + 1), filas.get(n), columnas, estilos);
        }
        return hoja;
    }

    private static void fila(Row fila, List<String> valores, List<Columna> columnas, Estilos estilos) {
        for (int n = 0; n < columnas.size(); n++) {
            String valor = valores.get(n);
            if (valor != null) {
                TipoDeColumna tipo = columnas.get(n).tipo();
                CellStyle estilo = switch (tipo) {
                    case FECHA -> estilos.fecha();
                    case ENTERO -> estilos.entero();
                    default -> estilos.importe();
                };
                LibroDeSalida.valor(fila.createCell(n), valor, tipo, estilo);
            }
        }
    }

    private static Estilos estilos(SXSSFWorkbook libro) {
        Font negrita = libro.createFont();
        negrita.setBold(true);
        CellStyle titulo = libro.createCellStyle();
        titulo.setFont(negrita);
        CellStyle importe = libro.createCellStyle();
        importe.setDataFormat(libro.createDataFormat().getFormat(FORMATO_IMPORTE));
        CellStyle fecha = libro.createCellStyle();
        fecha.setDataFormat(FECHA_CORTA);
        CellStyle total = libro.createCellStyle();
        total.cloneStyleFrom(importe);
        total.setFont(negrita);
        return new Estilos(titulo, importe, libro.createCellStyle(), fecha, total);
    }
}
