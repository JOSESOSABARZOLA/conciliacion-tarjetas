package com.veris.conciliacion.core.parsing;

import com.veris.conciliacion.core.pack.LayoutDelPack.ArchivoDelLayout;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.util.NumberToTextConverter;
import org.apache.poi.xssf.model.SharedStrings;
import org.apache.poi.xssf.model.StylesTable;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.xml.sax.Attributes;
import org.xml.sax.helpers.DefaultHandler;

/**
 * Lee la hoja de un Excel 2007+ mientras se recorre su XML, sin cargar el libro entero en memoria (AP-261): un reporte
 * de 53.000 filas cargado entero necesita más de 1 GB. Da lo mismo que {@link HojaXlsEnFlujo} con un Excel 97-2003: la
 * cabecera y las filas de datos como texto, con las reglas y los rechazos de {@link LibroExcel} (DEC-014, SEC-052).
 *
 * <p>Solo mira la fila de la cabecera y las de datos: lo que haya por encima no se lee. La cabecera se entrega en cuanto
 * se lee, por si quien lee quiere rechazar el archivo sin recorrer el resto (AP-341).
 */
final class HojaEnFlujo extends DefaultHandler {

    private static final String FILA = "row";
    private static final String CELDA = "c";
    private static final String VALOR = "v";
    private static final String FORMULA = "f";
    private static final String TEXTO_EN_LINEA = "is";
    private static final String TEXTO = "t";
    private static final String FONETICA = "rPh";
    private static final int LETRAS = 26;

    private final ArchivoDelLayout archivo;
    private final int filasMaximas;
    private final SharedStrings textos;
    private final StylesTable estilos;
    private final boolean base1904;
    private final Consumer<List<String>> alLeerLaCabecera;
    private final Map<Integer, Boolean> estilosDeFecha = new HashMap<>();

    private List<String> cabecera = List.of();
    private final List<HojaLeida.Fila> datos = new ArrayList<>();
    private final CeldasNoAdmitidas noAdmitidas = new CeldasNoAdmitidas();

    private int fila;
    private boolean filaQueSeLee;
    private List<String> celdas = new ArrayList<>();

    private int columna;
    private String tipo;
    private int estilo;
    private boolean conFormula;
    private boolean enTextoEnLinea;
    private boolean enFonetica;
    private boolean recogiendo;
    private final StringBuilder contenido = new StringBuilder();

    /**
     * @param textos la tabla de textos compartidos del libro
     * @param estilos los estilos del libro, para saber qué números son fechas; {@code null} si no tiene
     * @param base1904 si las fechas del libro cuentan desde 1904
     * @param alLeerLaCabecera recibe la cabecera en cuanto se lee; si lanza {@link LecturaNoValida}, la lectura se detiene
     */
    HojaEnFlujo(
            ArchivoDelLayout archivo,
            int filasMaximas,
            SharedStrings textos,
            StylesTable estilos,
            boolean base1904,
            Consumer<List<String>> alLeerLaCabecera) {
        this.archivo = archivo;
        this.filasMaximas = filasMaximas;
        this.textos = textos;
        this.estilos = estilos;
        this.base1904 = base1904;
        this.alLeerLaCabecera = alLeerLaCabecera;
    }

    /**
     * Lo leído, con las filas en el orden de la hoja.
     *
     * @throws LecturaNoValida si alguna celda de datos tiene una fórmula o un error
     */
    HojaLeida leida() {
        noAdmitidas.comprobar();
        datos.sort(Comparator.comparingInt(HojaLeida.Fila::linea));
        return new HojaLeida(cabecera, datos);
    }

    @Override
    public void startElement(String uri, String local, String calificado, Attributes atributos) {
        String elemento = local.isEmpty() ? calificado : local;
        if (FILA.equals(elemento)) {
            empezarFila(atributos.getValue("r"));
        } else if (filaQueSeLee) {
            switch (elemento) {
                case CELDA -> empezarCelda(atributos);
                case FORMULA -> conFormula = true;
                case VALOR -> recogiendo = true;
                case TEXTO_EN_LINEA -> enTextoEnLinea = true;
                case FONETICA -> enFonetica = true;
                case TEXTO -> recogiendo = enTextoEnLinea && !enFonetica;
                default -> {
                    // los demás elementos de la hoja no llevan datos
                }
            }
        }
    }

    @Override
    public void characters(char[] caracteres, int desde, int cuantos) {
        if (recogiendo) {
            contenido.append(caracteres, desde, cuantos);
        }
    }

    @Override
    public void endElement(String uri, String local, String calificado) {
        if (!filaQueSeLee) {
            return;
        }
        switch (local.isEmpty() ? calificado : local) {
            case VALOR, TEXTO -> recogiendo = false;
            case TEXTO_EN_LINEA -> enTextoEnLinea = false;
            case FONETICA -> enFonetica = false;
            case CELDA -> terminarCelda();
            case FILA -> terminarFila();
            default -> {
                // nada que cerrar
            }
        }
    }

    private void empezarFila(String numero) {
        fila = numero == null ? fila + 1 : Integer.parseInt(numero);
        if (fila > filasMaximas) {
            throw LibroExcel.demasiadasFilas(filasMaximas);
        }
        filaQueSeLee = esLaCabecera() || fila >= archivo.filaInicioDatos();
        celdas = new ArrayList<>();
        columna = -1;
    }

    private boolean esLaCabecera() {
        return archivo.tieneCabecera() && fila == archivo.filaInicioDatos() - 1;
    }

    private void empezarCelda(Attributes atributos) {
        String referencia = atributos.getValue("r");
        columna = referencia == null ? columna + 1 : columnaDe(referencia);
        tipo = atributos.getValue("t");
        String suEstilo = atributos.getValue("s");
        estilo = suEstilo == null ? 0 : Integer.parseInt(suEstilo);
        conFormula = false;
        contenido.setLength(0);
    }

    private void terminarCelda() {
        String texto = conFormula ? formula() : texto();
        while (celdas.size() < columna) {
            celdas.add("");
        }
        celdas.add(texto);
    }

    /** Una fórmula de la cabecera rechaza el archivo en el acto; una de datos se anota y se sigue leyendo (AP-541). */
    private String formula() {
        if (esLaCabecera()) {
            throw LibroExcel.formula(LibroExcel.CABECERA, columna);
        }
        noAdmitidas.formula(fila, columna);
        return "";
    }

    private String conError() {
        if (esLaCabecera()) {
            throw LibroExcel.celdaConError(LibroExcel.CABECERA, columna);
        }
        noAdmitidas.conError(fila, columna);
        return "";
    }

    private String texto() {
        String crudo = contenido.toString();
        if (tipo == null || "n".equals(tipo)) {
            return crudo.isEmpty() ? "" : numeroOFecha(crudo);
        }
        return switch (tipo) {
            case "s" ->
                crudo.isEmpty() ? "" : textos.getItemAt(Integer.parseInt(crudo)).getString();
            case "inlineStr", "str" -> crudo;
            case "b" -> Boolean.toString("1".equals(crudo));
            default -> conError();
        };
    }

    /**
     * El número llega como texto y se convierte en la misma llamada que lo escribe, igual que al leer el libro entero:
     * no se guarda en ninguna variable de coma flotante (R-09).
     */
    private String numeroOFecha(String crudo) {
        return esUnaFecha(crudo)
                ? LibroExcel.fecha(DateUtil.getLocalDateTime(Double.parseDouble(crudo), base1904))
                : NumberToTextConverter.toText(Double.parseDouble(crudo));
    }

    private boolean esUnaFecha(String crudo) {
        return DateUtil.isValidExcelDate(Double.parseDouble(crudo))
                && estilosDeFecha.computeIfAbsent(estilo, this::esDeFecha);
    }

    private boolean esDeFecha(int indice) {
        if (estilos == null || indice >= estilos.getNumCellStyles()) {
            return false;
        }
        XSSFCellStyle suEstilo = estilos.getStyleAt(indice);
        return suEstilo != null && DateUtil.isADateFormat(suEstilo.getDataFormat(), suEstilo.getDataFormatString());
    }

    private void terminarFila() {
        if (esLaCabecera()) {
            cabecera = List.copyOf(celdas);
            alLeerLaCabecera.accept(cabecera);
        } else if (celdas.stream().anyMatch(celda -> !celda.isEmpty())) {
            datos.add(new HojaLeida.Fila(fila, celdas));
        }
        filaQueSeLee = false;
    }

    /** La posición, desde 0, de la columna de una referencia como {@code AB12}. */
    private static int columnaDe(String referencia) {
        int posicion = 0;
        for (int i = 0; i < referencia.length() && Character.isLetter(referencia.charAt(i)); i++) {
            posicion = posicion * LETRAS + (Character.toUpperCase(referencia.charAt(i)) - 'A' + 1);
        }
        return posicion - 1;
    }
}
