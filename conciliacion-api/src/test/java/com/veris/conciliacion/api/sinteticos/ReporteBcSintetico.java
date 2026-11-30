package com.veris.conciliacion.api.sinteticos;

import com.veris.conciliacion.core.pack.LayoutDelPack.CampoDelLayout;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

/**
 * Escribe el reporte sintético de cuentas por cobrar abiertas de BC en Excel 97-2003 (AP-188, decisión 2). Las columnas
 * salen del layout del pack común, en su orden: las que el layout deja {@code POR_CONFIRMAR}, con su
 * {@code origen_provisional} (AP-190), que es la única fuente de esos nombres. Un campo sin nombre provisional no se
 * escribe. El formato real de BC sigue por confirmar (P-OCT-04): pendiente de validar con real.
 */
final class ReporteBcSintetico {

    private static final String HOJA = "CXC-ABIERTAS-SINTETICO";
    private static final String MONEDA = "USD";
    private static final String DEPARTAMENTO = "DEP-SINT-01";
    private static final String FORMA_PAGO = "TARJETA";
    private static final String CAJA = "CAJA-SINT-01";

    private ReporteBcSintetico() {}

    static byte[] escribir(List<CampoDelLayout> campos, List<PartidaBcSintetica> partidas) {
        List<CampoDelLayout> escritos = new ArrayList<>();
        List<String> cabecera = new ArrayList<>();
        for (CampoDelLayout campo : campos) {
            campo.columna().ifPresent(nombre -> {
                escritos.add(campo);
                cabecera.add(nombre);
            });
        }
        try (HSSFWorkbook libro = LibroSintetico.nuevo();
                ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            Sheet hoja = libro.createSheet(HOJA);
            Row titulos = hoja.createRow(0);
            for (int i = 0; i < cabecera.size(); i++) {
                titulos.createCell(i).setCellValue(cabecera.get(i));
            }
            for (PartidaBcSintetica partida : partidas) {
                Row fila = hoja.createRow(hoja.getPhysicalNumberOfRows());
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
            libro.write(salida);
            return salida.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String texto(String destino, PartidaBcSintetica partida) {
        return switch (destino) {
            case "lote" -> partida.lote();
            case "voucher" -> partida.voucher();
            case "asiento" -> partida.asiento();
            case "perfil" -> partida.perfil();
            case "moneda" -> MONEDA;
            case "fecha_registro" -> partida.fechaVencimiento().toString();
            case "departamento" -> DEPARTAMENTO;
            case "texto_transaccion" -> "Vale " + partida.voucher() + " (sintético)";
            case "autorizacion" -> partida.autorizacion();
            case "marca" -> partida.marca();
            case "cuenta_liquidador_ruc" -> partida.cuenta();
            case "forma_pago" -> FORMA_PAGO;
            case "caja_origen" -> CAJA;
            case "documento" -> partida.documento();
            default ->
                throw new IllegalStateException(
                        "El generador no sabe qué poner en el campo " + destino + " del reporte");
        };
    }
}
