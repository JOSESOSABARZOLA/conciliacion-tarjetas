package com.veris.conciliacion.api.sinteticos;

import com.veris.conciliacion.core.pack.LayoutDelPack.CampoDelLayout;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/**
 * Escribe el reporte sintético de cuentas por cobrar abiertas de BC en Excel 2007+, como el de AX (AP-201, AP-218). Las columnas
 * salen del layout del pack común, en su orden: las que el layout deja {@code POR_CONFIRMAR}, con su
 * {@code origen_provisional} (AP-190), que es la única fuente de esos nombres. Un campo sin nombre provisional no se
 * escribe, y las columnas que el layout ignora van vacías. El formato real de BC sigue por confirmar (P-OCT-04):
 * pendiente de validar con real.
 */
final class ReporteBcSintetico {

    private static final String HOJA = "CXC-ABIERTAS-SINTETICO";
    private static final String MONEDA = "USD";
    private static final String DEPARTAMENTO = "DEP-SINT-01";
    private static final String FORMA_PAGO = "TARJETA";
    private static final String IGNORAR = "ignorar";
    private static final int FILAS_EN_MEMORIA = 200;

    private ReporteBcSintetico() {}

    static byte[] escribir(List<CampoDelLayout> campos, List<PartidaBcSintetica> partidas) {
        try (XSSFWorkbook libro = LibroSintetico.nuevoXlsx()) {
            llenar(libro.createSheet(HOJA), campos, partidas);
            return LibroSintetico.bytes(libro);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * El mismo reporte, escrito en flujo: para los de decenas de miles de partidas de la medición de volumen (TSK-020),
     * que no caben en memoria como libro entero. Sus bytes no son fijos: lleva la fecha de hoy en sus propiedades.
     */
    static byte[] escribirEnFlujo(List<CampoDelLayout> campos, List<PartidaBcSintetica> partidas) {
        try (SXSSFWorkbook libro = new SXSSFWorkbook(null, FILAS_EN_MEMORIA, false, true);
                ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            llenar(libro.createSheet(HOJA), campos, partidas);
            libro.write(salida);
            return salida.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void llenar(Sheet hoja, List<CampoDelLayout> campos, List<PartidaBcSintetica> partidas) {
        List<CampoDelLayout> escritos = new ArrayList<>();
        List<String> cabecera = new ArrayList<>();
        for (CampoDelLayout campo : campos) {
            campo.columna().ifPresent(nombre -> {
                escritos.add(campo);
                cabecera.add(nombre);
            });
        }
        Row titulos = hoja.createRow(0);
        for (int i = 0; i < cabecera.size(); i++) {
            titulos.createCell(i).setCellValue(cabecera.get(i));
        }
        int siguiente = 1;
        for (PartidaBcSintetica partida : partidas) {
            Row fila = hoja.createRow(siguiente++);
            for (int i = 0; i < escritos.size(); i++) {
                String destino = escritos.get(i).destino();
                if ("valor_total".equals(destino)) {
                    // El importe, en una celda numérica, como en un export de Excel; el lector lo lee como texto
                    fila.createCell(i).setCellValue(partida.importe().doubleValue());
                } else {
                    fila.createCell(i).setCellValue(texto(destino, partida));
                }
            }
        }
    }

    private static String texto(String destino, PartidaBcSintetica partida) {
        return switch (destino) {
            case IGNORAR -> "";
            case "lote" -> partida.lote();
            case "voucher" -> partida.voucher();
            case "asiento" -> partida.asiento();
            case "perfil" -> partida.perfil();
            case "moneda" -> MONEDA;
            case "fecha_registro" -> partida.fechaVencimiento().toString();
            case "departamento" -> DEPARTAMENTO;
            case "autorizacion" -> partida.autorizacion();
            case "cuenta_liquidador_ruc" -> partida.cuenta();
            case "forma_pago" -> FORMA_PAGO;
            default ->
                throw new IllegalStateException(
                        "El generador no sabe qué poner en el campo " + destino + " del reporte");
        };
    }
}
