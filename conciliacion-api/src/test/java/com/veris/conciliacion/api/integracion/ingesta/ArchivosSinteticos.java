package com.veris.conciliacion.api.integracion.ingesta;

import com.veris.conciliacion.api.integracion.ConfiguracionDePrueba;
import com.veris.conciliacion.api.sinteticos.GeneradorDeSinteticos;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/**
 * Archivos sintéticos para las pruebas de la ingesta, generados al vuelo y nunca versionados. {@link #excel()} es solo
 * la firma OLE2 seguida de bytes al azar: pasa la comprobación del tipo, pero no se puede leer. {@link #liquidacion()}
 * es un Excel del generador (TSK-040), que se lee con el layout del pack. Pendiente de validar con real.
 */
public final class ArchivosSinteticos {

    private static final byte[] FIRMA_OLE2 = {
        (byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0, (byte) 0xA1, (byte) 0xB1, 0x1A, (byte) 0xE1
    };
    private static final int TAMANO_EXCEL = 4096;
    private static final SecureRandom AZAR = new SecureRandom();

    /** El corte de las liquidaciones sintéticas: un martes (DIN-01). */
    static final LocalDate CORTE = LocalDate.of(2026, 11, 24);

    /** Cada liquidación sale de una semilla distinta: la base de datos se comparte y las huellas no se repiten. */
    private static final AtomicLong SEMILLAS = new AtomicLong(AZAR.nextLong(1L << 40));

    private ArchivosSinteticos() {}

    /** Los tres Excel de una entrega sintética de Diners que se pueden leer con su layout, por su nombre de entrega. */
    static Map<String, byte[]> entregaDeLiquidacion() {
        return GeneradorDeSinteticos.excelesDeLaEntrega(
                Path.of(ConfiguracionDePrueba.RUTA_PACKS), CORTE, SEMILLAS.incrementAndGet());
    }

    /** El primer corte propio de las corridas de prueba: un martes, lejos del de las demás pruebas. */
    private static final LocalDate PRIMER_CORTE_PROPIO = LocalDate.of(2026, 1, 6);

    private static final AtomicInteger CORTES = new AtomicInteger();

    /**
     * Un martes que no ha usado ninguna otra prueba de esta ejecución: la base de datos se comparte, y una corrida
     * concilia todo lo validado de su corte. Salta {@link #CORTE}, que es la semana 46 desde el primero y la comparten
     * las pruebas de ingesta.
     */
    public static LocalDate nuevoCorte() {
        LocalDate corte = PRIMER_CORTE_PROPIO.plusWeeks(CORTES.getAndIncrement());
        return corte.equals(CORTE) ? nuevoCorte() : corte;
    }

    /** Una semilla que no ha usado ninguna otra prueba de esta ejecución. */
    public static long nuevaSemilla() {
        return SEMILLAS.incrementAndGet();
    }

    /** Un Excel de liquidación que se puede leer con su layout: el primero de una entrega nueva. */
    static byte[] liquidacion() {
        return entregaDeLiquidacion().values().iterator().next();
    }

    /** Una liquidación sintética con cambios: cada cambio recibe la hoja, con la cabecera en la fila 0, y la modifica. */
    static byte[] liquidacion(Consumer<Sheet> cambio) {
        return conCambio(liquidacion(), cambio);
    }

    /** Un Excel 97-2003 con un cambio en su primera hoja. */
    static byte[] conCambio(byte[] excel, Consumer<Sheet> cambio) {
        try (HSSFWorkbook libro = new HSSFWorkbook(new ByteArrayInputStream(excel));
                ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            cambio.accept(libro.getSheetAt(0));
            libro.write(salida);
            return salida.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Un reporte de BC sintético de una entrega nueva, que se lee con el layout del pack común (AP-190). */
    static byte[] reporteBc() {
        return GeneradorDeSinteticos.reporteBcDeLaEntrega(
                Path.of(ConfiguracionDePrueba.RUTA_PACKS), CORTE, SEMILLAS.incrementAndGet());
    }

    /**
     * Un reporte de BC sintético con cambios: cada cambio recibe la hoja, con la cabecera en la fila 0, y la modifica.
     */
    static byte[] reporteBc(Consumer<Sheet> cambio) {
        try (XSSFWorkbook libro = new XSSFWorkbook(new ByteArrayInputStream(reporteBc()));
                ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            cambio.accept(libro.getSheetAt(0));
            libro.write(salida);
            return salida.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** La columna de un nombre en la cabecera de la hoja. */
    static int columna(Sheet hoja, String nombre) {
        for (Cell celda : hoja.getRow(0)) {
            if (nombre.equals(celda.getStringCellValue())) {
                return celda.getColumnIndex();
            }
        }
        throw new IllegalArgumentException("La hoja no tiene la columna " + nombre);
    }

    /** Un Excel 97-2003 sintético, distinto cada vez: su huella nunca coincide con la de otra prueba. */
    static byte[] excel() {
        byte[] contenido = azar(TAMANO_EXCEL);
        System.arraycopy(FIRMA_OLE2, 0, contenido, 0, FIRMA_OLE2.length);
        return contenido;
    }

    static byte[] azar(int tamano) {
        byte[] contenido = new byte[tamano];
        AZAR.nextBytes(contenido);
        return contenido;
    }

    static byte[] zip(Map<String, byte[]> miembros) {
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(salida)) {
            for (Map.Entry<String, byte[]> miembro : miembros.entrySet()) {
                zip.putNextEntry(new ZipEntry(miembro.getKey()));
                zip.write(miembro.getValue());
                zip.closeEntry();
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return salida.toByteArray();
    }
}
