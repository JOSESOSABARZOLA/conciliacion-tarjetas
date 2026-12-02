package com.veris.conciliacion.api.sinteticos;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ooxml.POIXMLProperties;
import org.apache.poi.openxml4j.exceptions.InvalidFormatException;
import org.apache.poi.util.CodePageUtil;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/** Un libro de Excel marcado como sintético en sus propiedades, con las fechas fijas: sus bytes no cambian (SH-02). */
final class LibroSintetico {

    static final String TITULO = "Datos sintéticos (TSK-040) - pendiente-validar-con-real";

    /** La fecha de las propiedades de un .xlsx, que POI pondría en la de hoy. */
    private static final String FECHA_FIJA = "2026-01-01T00:00:00Z";

    /** La hora de cada parte del ZIP de un .xlsx, la mínima que admite el formato. */
    private static final LocalDateTime HORA_FIJA = LocalDateTime.of(1980, 1, 1, 0, 0);

    private LibroSintetico() {}

    static HSSFWorkbook nuevo() {
        HSSFWorkbook libro = new HSSFWorkbook();
        libro.createInformationProperties();
        libro.getSummaryInformation().getFirstSection().setCodepage(CodePageUtil.CP_UTF8);
        libro.getDocumentSummaryInformation().getFirstSection().setCodepage(CodePageUtil.CP_UTF8);
        libro.getSummaryInformation().setTitle(TITULO);
        return libro;
    }

    /** Un libro de Excel 2007+ con las propiedades fijas; se escribe con {@link #bytes(XSSFWorkbook)}. */
    static XSSFWorkbook nuevoXlsx() {
        XSSFWorkbook libro = new XSSFWorkbook();
        POIXMLProperties.CoreProperties propiedades = libro.getProperties().getCoreProperties();
        propiedades.setTitle(TITULO);
        propiedades.setCreator("TSK-040");
        try {
            propiedades.setCreated(FECHA_FIJA);
            propiedades.setModified(FECHA_FIJA);
        } catch (InvalidFormatException e) {
            throw new IllegalStateException("La fecha fija de las propiedades no es válida", e);
        }
        return libro;
    }

    /** Los bytes del libro con la hora de cada parte fija: con los mismos datos, los mismos bytes. */
    static byte[] bytes(XSSFWorkbook libro) throws IOException {
        ByteArrayOutputStream escrito = new ByteArrayOutputStream();
        libro.write(escrito);
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        try (ZipInputStream entrada = new ZipInputStream(new ByteArrayInputStream(escrito.toByteArray()));
                ZipOutputStream zip = new ZipOutputStream(salida)) {
            for (ZipEntry parte = entrada.getNextEntry(); parte != null; parte = entrada.getNextEntry()) {
                ZipEntry fija = new ZipEntry(parte.getName());
                fija.setTimeLocal(HORA_FIJA);
                zip.putNextEntry(fija);
                zip.write(entrada.readAllBytes());
                zip.closeEntry();
            }
        }
        return salida.toByteArray();
    }
}
