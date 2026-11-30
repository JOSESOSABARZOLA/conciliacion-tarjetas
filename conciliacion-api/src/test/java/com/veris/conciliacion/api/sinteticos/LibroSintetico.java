package com.veris.conciliacion.api.sinteticos;

import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.util.CodePageUtil;

/** Un libro de Excel 97-2003 marcado como sintético en sus propiedades, sin fechas: sus bytes no cambian. */
final class LibroSintetico {

    static final String TITULO = "Datos sintéticos (TSK-040) - pendiente-validar-con-real";

    private LibroSintetico() {}

    static HSSFWorkbook nuevo() {
        HSSFWorkbook libro = new HSSFWorkbook();
        libro.createInformationProperties();
        libro.getSummaryInformation().getFirstSection().setCodepage(CodePageUtil.CP_UTF8);
        libro.getDocumentSummaryInformation().getFirstSection().setCodepage(CodePageUtil.CP_UTF8);
        libro.getSummaryInformation().setTitle(TITULO);
        return libro;
    }
}
