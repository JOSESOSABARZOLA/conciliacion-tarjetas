package com.veris.conciliacion.core.parsing;

import com.veris.conciliacion.core.pack.LayoutDelPack.ArchivoDelLayout;
import java.io.IOException;
import java.io.InputStream;
import org.apache.poi.EncryptedDocumentException;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;

/**
 * Lee un Excel 97-2003 (HSSF) como texto, con las reglas de {@link LibroExcel}. El formato binario no tiene entidades
 * externas.
 */
public final class LectorXls {

    private LectorXls() {}

    /**
     * @param contenido el archivo; lo cierra quien lo abrió
     * @param archivo cómo es el archivo según su layout
     * @param filasMaximas el máximo de filas de la hoja, cabecera incluida
     * @throws LecturaNoValida si no se puede leer con esas reglas
     */
    public static HojaLeida leer(InputStream contenido, ArchivoDelLayout archivo, int filasMaximas) {
        try (HSSFWorkbook libro = new HSSFWorkbook(contenido)) {
            return LibroExcel.leer(libro, archivo, filasMaximas);
        } catch (EncryptedDocumentException e) {
            throw new LecturaNoValida("El Excel está cifrado");
        } catch (IOException | RuntimeException e) {
            if (e instanceof LecturaNoValida noValida) {
                throw noValida;
            }
            throw new LecturaNoValida(
                    "No es un Excel 97-2003 que se pueda leer: " + e.getClass().getSimpleName());
        }
    }
}
