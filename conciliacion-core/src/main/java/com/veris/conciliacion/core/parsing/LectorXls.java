package com.veris.conciliacion.core.parsing;

import com.veris.conciliacion.core.pack.LayoutDelPack.ArchivoDelLayout;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.function.Consumer;
import org.apache.poi.EncryptedDocumentException;
import org.apache.poi.hssf.eventusermodel.HSSFEventFactory;
import org.apache.poi.hssf.eventusermodel.HSSFRequest;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.poifs.filesystem.POIFSFileSystem;

/**
 * Lee un Excel 97-2003 (HSSF) como texto, con las reglas de {@link LibroExcel}. El formato binario no tiene entidades
 * externas.
 *
 * <p>Recorre la hoja en flujo, con la API de eventos de POI, en lugar de cargar el libro entero (AP-389): en memoria
 * queda el archivo y lo leído, no el modelo de objetos del libro.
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
     * Lo mismo, entregando la cabecera en cuanto se lee, antes de recorrer las filas de datos (AP-341).
     *
     * @param alLeerLaCabecera recibe la cabecera antes de leer las filas; si lanza {@link LecturaNoValida}, la lectura
     *     se detiene con ese motivo
     */
    public static HojaLeida leer(
            InputStream contenido,
            ArchivoDelLayout archivo,
            int filasMaximas,
            Consumer<List<String>> alLeerLaCabecera) {
        try (POIFSFileSystem sistema = new POIFSFileSystem(contenido)) {
            HojaXlsEnFlujo hoja = new HojaXlsEnFlujo(archivo, filasMaximas, alLeerLaCabecera);
            HSSFRequest peticion = new HSSFRequest();
            peticion.addListenerForAllRecords(hoja);
            // El mismo libro que abriría POI entero: rechaza los Excel 5.0/95, que no son 97-2003
            String libro = HSSFWorkbook.getWorkbookDirEntryName(sistema.getRoot());
            try (InputStream registros = sistema.createDocumentInputStream(libro)) {
                new HSSFEventFactory().processEvents(peticion, registros);
            }
            return hoja.leida();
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
