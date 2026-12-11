package com.veris.conciliacion.core.parsing;

import com.veris.conciliacion.core.pack.LayoutDelPack.ArchivoDelLayout;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.function.Consumer;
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
        return leer(contenido, archivo, filasMaximas, cabecera -> {});
    }

    /**
     * Lo mismo, entregando la cabecera en cuanto se lee (AP-341). El libro ya está entero en memoria: lo que se ahorra
     * es recorrer y convertir sus filas.
     *
     * @param alLeerLaCabecera recibe la cabecera antes de leer las filas; si lanza {@link LecturaNoValida}, la lectura
     *     se detiene con ese motivo
     */
    public static HojaLeida leer(
            InputStream contenido,
            ArchivoDelLayout archivo,
            int filasMaximas,
            Consumer<List<String>> alLeerLaCabecera) {
        try (HSSFWorkbook libro = new HSSFWorkbook(contenido)) {
            return LibroExcel.leer(libro, archivo, filasMaximas, alLeerLaCabecera);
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
