package com.veris.conciliacion.core.parsing;

import com.veris.conciliacion.core.pack.LayoutDelPack.ArchivoDelLayout;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import javax.xml.parsers.ParserConfigurationException;
import org.apache.poi.EncryptedDocumentException;
import org.apache.poi.openxml4j.exceptions.OpenXML4JException;
import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.apache.poi.util.XMLHelper;
import org.apache.poi.xssf.eventusermodel.ReadOnlySharedStringsTable;
import org.apache.poi.xssf.eventusermodel.XSSFReader;
import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.XMLReader;
import org.xml.sax.helpers.DefaultHandler;

/**
 * Lee un Excel 2007+ (XSSF) como texto, con las reglas de {@link LibroExcel} y las de un ZIP no confiable (DEC-014): el
 * contenido descomprimido y la relación de compresión de cada parte están acotados, y POI lee el XML sin entidades
 * externas ni declaraciones de tipo de documento.
 *
 * <p>Recorre la hoja en flujo, con la API de eventos de POI, en lugar de cargar el libro entero (AP-261): la memoria
 * que usa depende del tamaño de las partes del archivo, que está acotado, y no del modelo de objetos del libro.
 */
public final class LectorXlsx {

    /** Un libro con una hoja tiene unas pocas partes; un número muy grande es un ZIP fabricado. */
    private static final int PARTES_MAXIMAS = 1_000;

    private static final int ESCALA_DE_LA_RELACION = 6;

    /*
     * POI no tiene una excepción propia para sus límites de descompresión: lanza un IOException que solo se distingue por
     * el texto (ZipArchiveThresholdInputStream, POI 6.0.0). LectorXlsxTest fija cada texto: si una versión nueva de POI
     * lo cambia, la prueba falla en vez de volver en silencio al mensaje genérico (AP-341).
     */
    private static final String POI_DESCOMPRIMIDO = "max size of the expanded data";
    private static final String POI_RELACION = "max. ratio of compressed file size";
    private static final String POI_PARTES = "more internal file entries than expected";

    private LectorXlsx() {}

    /**
     * Los límites de descompresión del libro, que es un ZIP.
     *
     * @param descomprimidoMaximo el tamaño máximo de una parte descomprimida, en bytes
     * @param relacionMaxima cuántas veces puede crecer una parte al descomprimirse
     */
    public record Limites(long descomprimidoMaximo, int relacionMaxima) {}

    /**
     * @param contenido el archivo; lo cierra quien lo abrió
     * @param archivo cómo es el archivo según su layout
     * @param filasMaximas el máximo de filas de la hoja, cabecera incluida
     * @throws LecturaNoValida si no se puede leer con esas reglas
     */
    public static HojaLeida leer(InputStream contenido, ArchivoDelLayout archivo, int filasMaximas, Limites limites) {
        return leer(contenido, archivo, filasMaximas, limites, cabecera -> {});
    }

    /**
     * Lo mismo, entregando la cabecera en cuanto se lee, antes de recorrer las filas (AP-341).
     *
     * @param alLeerLaCabecera recibe la cabecera; si lanza {@link LecturaNoValida}, la lectura se detiene con ese motivo
     *     y el resto de la hoja no se lee
     */
    public static HojaLeida leer(
            InputStream contenido,
            ArchivoDelLayout archivo,
            int filasMaximas,
            Limites limites,
            Consumer<List<String>> alLeerLaCabecera) {
        // POI guarda estos límites en estáticos: se fijan antes de cada lectura, siempre con los de la configuración
        ZipSecureFile.setMaxEntrySize(limites.descomprimidoMaximo());
        ZipSecureFile.setMinInflateRatio(BigDecimal.ONE
                .divide(BigDecimal.valueOf(limites.relacionMaxima()), ESCALA_DE_LA_RELACION, RoundingMode.UP)
                .doubleValue());
        ZipSecureFile.setMaxFileCount(PARTES_MAXIMAS);
        OPCPackage paquete = null;
        try {
            paquete = OPCPackage.open(contenido);
            return leer(paquete, archivo, filasMaximas, alLeerLaCabecera);
        } catch (EncryptedDocumentException e) {
            throw new LecturaNoValida("El Excel está cifrado");
        } catch (IOException | OpenXML4JException | SAXException | ParserConfigurationException | RuntimeException e) {
            if (e instanceof LecturaNoValida noValida) {
                throw noValida;
            }
            throw limiteSuperado(e, limites)
                    .orElseGet(() -> new LecturaNoValida("No es un Excel 2007 o posterior (.xlsx) que se pueda leer: "
                            + e.getClass().getSimpleName()));
        } finally {
            if (paquete != null) {
                // Solo se lee: se suelta sin guardar nada
                paquete.revert();
            }
        }
    }

    /**
     * Si el libro se rechazó por uno de los límites de descompresión, ese límite con su valor: sin esto, el usuario ve un
     * archivo que parece dañado cuando lo que pasa es que es demasiado grande (AP-341).
     */
    private static Optional<LecturaNoValida> limiteSuperado(Exception error, Limites limites) {
        for (Throwable causa = error; causa != null; causa = causa.getCause()) {
            String texto = causa instanceof IOException ? String.valueOf(causa.getMessage()) : "";
            if (texto.contains(POI_DESCOMPRIMIDO)) {
                return Optional.of(new LecturaNoValida("Una parte del Excel ocupa más de "
                        + limites.descomprimidoMaximo() + " bytes descomprimida y el máximo es "
                        + limites.descomprimidoMaximo() + " (DEC-014)"));
            }
            if (texto.contains(POI_RELACION)) {
                return Optional.of(new LecturaNoValida("Una parte del Excel crece más de " + limites.relacionMaxima()
                        + " veces al descomprimirse y el máximo es " + limites.relacionMaxima() + " (DEC-014)"));
            }
            if (texto.contains(POI_PARTES)) {
                return Optional.of(new LecturaNoValida("El Excel trae más de " + PARTES_MAXIMAS
                        + " partes y el máximo es " + PARTES_MAXIMAS + " (DEC-014)"));
            }
        }
        return Optional.empty();
    }

    private static HojaLeida leer(
            OPCPackage paquete, ArchivoDelLayout archivo, int filasMaximas, Consumer<List<String>> alLeerLaCabecera)
            throws IOException, OpenXML4JException, SAXException, ParserConfigurationException {
        XSSFReader lector = new XSSFReader(paquete);
        int indice = LibroExcel.indiceDeLaHoja(archivo, contarHojas(lector));
        HojaEnFlujo manejador = new HojaEnFlujo(
                archivo,
                filasMaximas,
                new ReadOnlySharedStringsTable(paquete, false),
                lector.getStylesTable(),
                base1904(lector),
                alLeerLaCabecera);
        try (InputStream hoja = hoja(lector, indice)) {
            recorrer(hoja, manejador);
        }
        return manejador.leida();
    }

    private static int contarHojas(XSSFReader lector) throws IOException, OpenXML4JException {
        int hojas = 0;
        Iterator<InputStream> todas = lector.getSheetsData();
        while (todas.hasNext()) {
            todas.next().close();
            hojas++;
        }
        return hojas;
    }

    /** La hoja en la posición pedida, en el orden del libro. */
    private static InputStream hoja(XSSFReader lector, int indice) throws IOException, OpenXML4JException {
        Iterator<InputStream> todas = lector.getSheetsData();
        for (int i = 0; i < indice; i++) {
            todas.next().close();
        }
        return todas.next();
    }

    /** Si las fechas del libro cuentan desde 1904, como dice la parte del libro. */
    private static boolean base1904(XSSFReader lector)
            throws IOException, OpenXML4JException, SAXException, ParserConfigurationException {
        boolean[] base1904 = {false};
        try (InputStream libro = lector.getWorkbookData()) {
            recorrer(libro, new DefaultHandler() {
                @Override
                public void startElement(String uri, String local, String calificado, Attributes atributos) {
                    if ("workbookPr".equals(local.isEmpty() ? calificado : local)) {
                        String valor = atributos.getValue("date1904");
                        base1904[0] = "1".equals(valor) || "true".equals(valor);
                    }
                }
            });
        }
        return base1904[0];
    }

    private static void recorrer(InputStream parte, DefaultHandler manejador)
            throws IOException, SAXException, ParserConfigurationException {
        XMLReader xml = XMLHelper.newXMLReader();
        xml.setContentHandler(manejador);
        xml.parse(new InputSource(parte));
    }
}
