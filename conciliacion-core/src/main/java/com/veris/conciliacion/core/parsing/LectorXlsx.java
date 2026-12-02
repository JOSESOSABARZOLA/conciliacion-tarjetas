package com.veris.conciliacion.core.parsing;

import com.veris.conciliacion.core.pack.LayoutDelPack.ArchivoDelLayout;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import org.apache.poi.EncryptedDocumentException;
import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/**
 * Lee un Excel 2007+ (XSSF) como texto, con las reglas de {@link LibroExcel} y las de un ZIP no confiable (DEC-014): el
 * contenido descomprimido y la relación de compresión de cada parte están acotados, y POI lee el XML sin entidades
 * externas ni declaraciones de tipo de documento.
 */
public final class LectorXlsx {

    /** Un libro con una hoja tiene unas pocas partes; un número muy grande es un ZIP fabricado. */
    private static final int PARTES_MAXIMAS = 1_000;

    private static final int ESCALA_DE_LA_RELACION = 6;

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
        // POI guarda estos límites en estáticos: se fijan antes de cada lectura, siempre con los de la configuración
        ZipSecureFile.setMaxEntrySize(limites.descomprimidoMaximo());
        ZipSecureFile.setMinInflateRatio(BigDecimal.ONE
                .divide(BigDecimal.valueOf(limites.relacionMaxima()), ESCALA_DE_LA_RELACION, RoundingMode.UP)
                .doubleValue());
        ZipSecureFile.setMaxFileCount(PARTES_MAXIMAS);
        try (XSSFWorkbook libro = new XSSFWorkbook(contenido)) {
            return LibroExcel.leer(libro, archivo, filasMaximas);
        } catch (EncryptedDocumentException e) {
            throw new LecturaNoValida("El Excel está cifrado");
        } catch (IOException | RuntimeException e) {
            if (e instanceof LecturaNoValida noValida) {
                throw noValida;
            }
            throw new LecturaNoValida("No es un Excel 2007 o posterior (.xlsx) que se pueda leer: "
                    + e.getClass().getSimpleName());
        }
    }
}
