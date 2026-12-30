package com.veris.conciliacion.core.parsing;

import com.veris.conciliacion.core.pack.LayoutDelPack.ArchivoDelLayout;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;
import org.apache.poi.hssf.eventusermodel.HSSFListener;
import org.apache.poi.hssf.record.BOFRecord;
import org.apache.poi.hssf.record.BlankRecord;
import org.apache.poi.hssf.record.BoolErrRecord;
import org.apache.poi.hssf.record.BoundSheetRecord;
import org.apache.poi.hssf.record.DateWindow1904Record;
import org.apache.poi.hssf.record.EOFRecord;
import org.apache.poi.hssf.record.ExtendedFormatRecord;
import org.apache.poi.hssf.record.FormatRecord;
import org.apache.poi.hssf.record.FormulaRecord;
import org.apache.poi.hssf.record.LabelRecord;
import org.apache.poi.hssf.record.LabelSSTRecord;
import org.apache.poi.hssf.record.MulBlankRecord;
import org.apache.poi.hssf.record.MulRKRecord;
import org.apache.poi.hssf.record.NumberRecord;
import org.apache.poi.hssf.record.RKRecord;
import org.apache.poi.hssf.record.Record;
import org.apache.poi.hssf.record.RowRecord;
import org.apache.poi.hssf.record.SSTRecord;
import org.apache.poi.ss.usermodel.BuiltinFormats;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.util.NumberToTextConverter;

/**
 * Lee la hoja de un Excel 97-2003 mientras se recorren sus registros, sin cargar el libro entero en memoria (AP-389):
 * cargado entero, un libro necesita unos 7 KB por fila, unos 410 MB para 60.000 filas. Da lo mismo que leer el libro
 * entero: la cabecera y las filas de datos como texto, con las mismas reglas y los mismos rechazos (DEC-014, SEC-052),
 * y lo mismo que {@link HojaEnFlujo} con un Excel 2007+.
 *
 * <p>El libro es una sucesión de registros: primero los del libro (hojas, textos compartidos, formatos y estilos) y
 * después, hoja a hoja, los de sus filas y celdas, en orden. Solo mira la fila de la cabecera y las de datos de la hoja
 * del layout: lo que haya por encima, o en otras hojas, no se lee. La cabecera se entrega en cuanto se lee, antes de la
 * primera celda de datos (AP-341).
 */
final class HojaXlsEnFlujo implements HSSFListener {

    private final ArchivoDelLayout archivo;
    private final int filasMaximas;
    private final Consumer<List<String>> alLeerLaCabecera;

    private int hojas;
    private int hojaQueSeLee = -1;
    private int hojaActual = -1;
    private int profundidad;
    private SSTRecord textos;
    private boolean base1904;
    private final Map<Integer, String> formatos = new HashMap<>();
    private final List<ExtendedFormatRecord> estilos = new ArrayList<>();
    private final Map<Integer, Boolean> estilosDeFecha = new HashMap<>();

    private boolean hojaLeida;
    private boolean cabeceraEntregada;
    private List<String> cabecera = List.of();
    private final TreeMap<Integer, List<String>> filas = new TreeMap<>();
    private final CeldasNoAdmitidas noAdmitidas = new CeldasNoAdmitidas();

    /** @param alLeerLaCabecera recibe la cabecera en cuanto se lee; si lanza {@link LecturaNoValida}, la lectura se detiene */
    HojaXlsEnFlujo(ArchivoDelLayout archivo, int filasMaximas, Consumer<List<String>> alLeerLaCabecera) {
        this.archivo = archivo;
        this.filasMaximas = filasMaximas;
        this.alLeerLaCabecera = alLeerLaCabecera;
    }

    /**
     * Lo leído, con las filas en el orden de la hoja.
     *
     * @throws LecturaNoValida si no tiene la hoja del layout, o alguna celda de datos tiene una fórmula o un error
     */
    HojaLeida leida() {
        if (!hojaLeida) {
            throw new LecturaNoValida("No es un Excel 97-2003 que se pueda leer: no tiene la hoja que pide el layout");
        }
        noAdmitidas.comprobar();
        List<HojaLeida.Fila> datos = new ArrayList<>();
        filas.forEach((indice, celdas) -> {
            if (indice + 1 >= archivo.filaInicioDatos() && celdas.stream().anyMatch(celda -> !celda.isEmpty())) {
                datos.add(new HojaLeida.Fila(indice + 1, celdas));
            }
        });
        return new HojaLeida(cabecera, datos);
    }

    @Override
    public void processRecord(Record registro) {
        switch (registro) {
            case BOFRecord inicio -> empezar(inicio);
            case EOFRecord fin -> terminar();
            case BoundSheetRecord hoja -> hojas++;
            case SSTRecord tabla -> textos = tabla;
            case DateWindow1904Record ventana -> base1904 = ventana.getWindowing() == 1;
            case FormatRecord formato -> formatos.put(formato.getIndexCode(), formato.getFormatString());
            case ExtendedFormatRecord estilo -> estilos.add(estilo);
            default -> {
                if (enLaHoja()) {
                    celdaOFila(registro);
                }
            }
        }
    }

    private void empezar(BOFRecord inicio) {
        if (profundidad == 0 && inicio.getType() != BOFRecord.TYPE_WORKBOOK) {
            if (hojaQueSeLee < 0) {
                hojaQueSeLee = LibroExcel.indiceDeLaHoja(archivo, hojas);
            }
            hojaActual++;
        }
        profundidad++;
    }

    private void terminar() {
        profundidad--;
        if (profundidad == 0 && hojaActual >= 0 && hojaActual == hojaQueSeLee) {
            entregarLaCabecera();
            hojaLeida = true;
        }
    }

    /** Solo los registros de la propia hoja: un gráfico incrustado es otra sucesión de registros dentro de ella. */
    private boolean enLaHoja() {
        return profundidad == 1 && hojaActual >= 0 && hojaActual == hojaQueSeLee && !hojaLeida;
    }

    private void celdaOFila(Record registro) {
        switch (registro) {
            case RowRecord fila -> comprobarLaFila(fila.getRowNumber());
            case NumberRecord numero ->
                celda(numero.getRow(), numero.getColumn(), () -> numero(numero::getValue, numero.getXFIndex()));
            case RKRecord numero ->
                celda(numero.getRow(), numero.getColumn(), () -> numero(numero::getRKNumber, numero.getXFIndex()));
            case MulRKRecord numeros -> {
                for (int i = 0; i < numeros.getNumColumns(); i++) {
                    int indice = i;
                    celda(
                            numeros.getRow(),
                            numeros.getFirstColumn() + i,
                            () -> numero(() -> numeros.getRKNumberAt(indice), numeros.getXFAt(indice)));
                }
            }
            case LabelSSTRecord texto ->
                celda(
                        texto.getRow(),
                        texto.getColumn(),
                        () -> textos.getString(texto.getSSTIndex()).getString());
            case LabelRecord texto -> celda(texto.getRow(), texto.getColumn(), texto::getValue);
            case BoolErrRecord valor ->
                celda(
                        valor.getRow(),
                        valor.getColumn(),
                        () -> valor.isError()
                                ? conError(valor.getRow(), valor.getColumn())
                                : Boolean.toString(valor.getBooleanValue()));
            case BlankRecord vacia -> celda(vacia.getRow(), vacia.getColumn(), () -> "");
            case MulBlankRecord vacias -> {
                for (int i = 0; i < vacias.getNumColumns(); i++) {
                    celda(vacias.getRow(), vacias.getFirstColumn() + i, () -> "");
                }
            }
            case FormulaRecord formula ->
                celda(formula.getRow(), formula.getColumn(), () -> formula(formula.getRow(), formula.getColumn()));
            default -> {
                // los demás registros de la hoja no llevan datos
            }
        }
    }

    private void comprobarLaFila(int indice) {
        if (indice + 1 > filasMaximas) {
            throw LibroExcel.demasiadasFilas(filasMaximas);
        }
    }

    /** Una celda: su valor solo se mira si su fila se lee, así que una fórmula por encima de la cabecera no rechaza. */
    private void celda(int fila, int columna, Supplier<String> valor) {
        comprobarLaFila(fila);
        if (fila > indiceDeLaCabecera()) {
            entregarLaCabecera();
        }
        if (!esLaCabecera(fila) && fila + 1 < archivo.filaInicioDatos()) {
            return;
        }
        List<String> celdas = filas.computeIfAbsent(fila, indice -> new ArrayList<>());
        String texto = valor.get();
        while (celdas.size() <= columna) {
            celdas.add("");
        }
        celdas.set(columna, texto);
    }

    private int indiceDeLaCabecera() {
        return archivo.tieneCabecera() ? archivo.filaInicioDatos() - 2 : -1;
    }

    private boolean esLaCabecera(int fila) {
        return archivo.tieneCabecera() && fila == indiceDeLaCabecera();
    }

    private void entregarLaCabecera() {
        if (cabeceraEntregada || !archivo.tieneCabecera()) {
            return;
        }
        cabeceraEntregada = true;
        List<String> celdas = filas.remove(indiceDeLaCabecera());
        cabecera = celdas == null ? List.of() : List.copyOf(celdas);
        alLeerLaCabecera.accept(cabecera);
    }

    /** Una fórmula de la cabecera rechaza el archivo en el acto; una de datos se anota y se sigue leyendo (AP-541). */
    private String formula(int fila, int columna) {
        if (esLaCabecera(fila)) {
            throw LibroExcel.formula(LibroExcel.CABECERA, columna);
        }
        noAdmitidas.formula(fila + 1, columna);
        return "";
    }

    private String conError(int fila, int columna) {
        if (esLaCabecera(fila)) {
            throw LibroExcel.celdaConError(LibroExcel.CABECERA, columna);
        }
        noAdmitidas.conError(fila + 1, columna);
        return "";
    }

    /**
     * Un número, tal como lo muestra Excel, o una fecha si su estilo es de fecha. El valor se lee en la misma llamada que
     * lo escribe: no se guarda en ninguna variable de coma flotante (R-09).
     */
    private String numero(DoubleSupplier valor, int estilo) {
        return DateUtil.isValidExcelDate(valor.getAsDouble()) && estilosDeFecha.computeIfAbsent(estilo, this::esDeFecha)
                ? LibroExcel.fecha(DateUtil.getLocalDateTime(valor.getAsDouble(), base1904))
                : NumberToTextConverter.toText(valor.getAsDouble());
    }

    /** Como al leer el libro entero: el formato del libro con ese índice o, si no lo define, el integrado de Excel. */
    private boolean esDeFecha(int estilo) {
        if (estilo < 0 || estilo >= estilos.size()) {
            return false;
        }
        int formato = estilos.get(estilo).getFormatIndex();
        String patron =
                formatos.containsKey(formato) ? formatos.get(formato) : BuiltinFormats.getBuiltinFormat(formato);
        return DateUtil.isADateFormat(formato, patron);
    }
}
