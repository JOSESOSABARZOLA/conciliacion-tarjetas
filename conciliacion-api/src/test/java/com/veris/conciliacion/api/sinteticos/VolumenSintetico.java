package com.veris.conciliacion.api.sinteticos;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Una entrega sintética de Diners del tamaño que haga falta, para medir el motor con volumen (TSK-020; RNF-001,
 * RNF-004, RNF-005): los tres Excel en un ZIP y el reporte de cuentas por cobrar. No tiene casos: cada vale tiene su
 * partida o no la tiene, y el reporte trae además partidas sin vale. Todo es inventado; con la misma semilla salen los
 * mismos vales y partidas.
 */
public final class VolumenSintetico {

    private static final BigDecimal COMISION_SINTETICA = new BigDecimal("0.0450");
    private static final int VALES_POR_BLOQUE = 1_000;
    private static final int DIAS_DE_LA_SEMANA = 7;
    private static final int CENTAVOS_MINIMOS = 500;
    private static final int CENTAVOS_RANGO = 49_501;
    private static final int PRIMER_VOUCHER = 100_000;
    private static final int PRIMER_VOUCHER_SIN_VALE = 800_000;
    private static final int PRIMERA_AUTORIZACION = 100_000;
    private static final int AUTORIZACIONES = 900_000;
    private static final int PRIMER_LOTE = 200_000;
    private static final int PRIMERA_LIQUIDACION = 30_000_000;

    private VolumenSintetico() {}

    /**
     * Lo generado.
     *
     * @param zip la entrega, con sus tres Excel
     * @param reporteBc el reporte de cuentas por cobrar, en Excel 2007+
     * @param vales cuántos vales trae la entrega
     * @param valesConPartida cuántos de ellos tienen su partida en el reporte
     * @param partidas cuántas partidas trae el reporte
     */
    public record Entrega(byte[] zip, byte[] reporteBc, int vales, int valesConPartida, int partidas) {}

    /**
     * @param vales cuántos vales, repartidos entre los tres archivos en bloques de mil
     * @param valesConPartida cuántos tienen su partida en el reporte, con sus mismas llaves, su valor y su fecha
     * @param partidasSinVale cuántas partidas más trae el reporte, sin vale en la entrega
     */
    public static Entrega generar(
            Path config, LocalDate corte, long semilla, int vales, int valesConPartida, int partidasSinVale) {
        LayoutsDelRepositorio layouts = LayoutsDelRepositorio.leer(config);
        Random azar = new Random(semilla);
        List<ValeSintetico> todos = vales(corte, vales, azar);
        List<PartidaBcSintetica> partidas = new ArrayList<>();
        for (int i = 0; i < valesConPartida; i++) {
            // Uno de cada tres vales es de cada archivo: se toman salteados para que todos tengan partidas
            partidas.add(partida(todos.get(salteado(i, vales)), partidas.size()));
        }
        for (int i = 0; i < partidasSinVale; i++) {
            partidas.add(new PartidaBcSintetica(
                    Integer.toString(PRIMER_LOTE - 1 - i % VALES_POR_BLOQUE),
                    Integer.toString(PRIMER_VOUCHER_SIN_VALE + i),
                    Integer.toString(PRIMERA_AUTORIZACION + azar.nextInt(AUTORIZACIONES)),
                    asiento(partidas.size()),
                    EscenarioDiners.PERFIL_DINERS,
                    importe(azar),
                    corte.minusDays(DIAS_DE_LA_SEMANA),
                    EscenarioDiners.CUENTA_DINERS,
                    CasoSintetico.PARTIDA_SIN_VALE));
        }
        return new Entrega(
                zip(layouts, todos, EscenarioDiners.fechaDePago(corte)),
                ReporteBcSintetico.escribirEnFlujo(layouts.reporteBc().campos(), partidas),
                vales,
                valesConPartida,
                partidas.size());
    }

    /** Recorre los vales salteando de archivo en archivo: el 0 del primero, el 0 del segundo, el 0 del tercero… */
    private static int salteado(int orden, int vales) {
        int archivos = GrupoDiners.values().length;
        int porArchivo = vales / archivos;
        return orden % archivos * porArchivo + orden / archivos;
    }

    private static List<ValeSintetico> vales(LocalDate corte, int vales, Random azar) {
        GrupoDiners[] grupos = GrupoDiners.values();
        if (vales % (grupos.length * VALES_POR_BLOQUE) != 0) {
            throw new IllegalArgumentException("Los vales se reparten en bloques de " + VALES_POR_BLOQUE + " entre "
                    + grupos.length + " archivos");
        }
        List<ValeSintetico> todos = new ArrayList<>(vales);
        int porArchivo = vales / grupos.length;
        int bloques = 0;
        for (GrupoDiners grupo : grupos) {
            for (int enElArchivo = 0; enElArchivo < porArchivo; enElArchivo++) {
                if (enElArchivo % VALES_POR_BLOQUE == 0) {
                    bloques++;
                }
                boolean primero = todos.isEmpty();
                BigDecimal total = importe(azar);
                BigDecimal comision = total.multiply(COMISION_SINTETICA).setScale(2, RoundingMode.HALF_UP);
                todos.add(new ValeSintetico(
                        grupo,
                        "DINERS",
                        enElArchivo / VALES_POR_BLOQUE + 1,
                        Integer.toString(PRIMERA_LIQUIDACION + bloques),
                        Integer.toString(PRIMER_LOTE + bloques),
                        Integer.toString(PRIMER_VOUCHER + todos.size()),
                        Integer.toString(PRIMERA_AUTORIZACION + azar.nextInt(AUTORIZACIONES)),
                        primero ? corte : corte.minusDays(azar.nextInt(DIAS_DE_LA_SEMANA)),
                        total,
                        comision,
                        total.subtract(comision),
                        BigDecimal.ZERO,
                        BigDecimal.ZERO,
                        0,
                        false,
                        CasoSintetico.EXACTO));
            }
        }
        return todos;
    }

    private static PartidaBcSintetica partida(ValeSintetico vale, int orden) {
        return new PartidaBcSintetica(
                vale.lote(),
                vale.voucher(),
                vale.autorizacion(),
                asiento(orden),
                EscenarioDiners.PERFIL_DINERS,
                vale.total(),
                vale.fechaVale(),
                EscenarioDiners.CUENTA_DINERS,
                vale.caso());
    }

    private static String asiento(int orden) {
        return "AS-VOL-%07d".formatted(orden + 1);
    }

    /** Entre 5.00 y 500.00, con 2 decimales exactos. */
    private static BigDecimal importe(Random azar) {
        return BigDecimal.valueOf(CENTAVOS_MINIMOS + azar.nextInt(CENTAVOS_RANGO), 2);
    }

    private static byte[] zip(LayoutsDelRepositorio layouts, List<ValeSintetico> vales, LocalDate fechaDePago) {
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(salida)) {
            for (GrupoDiners grupo : GrupoDiners.values()) {
                zip.putNextEntry(new ZipEntry(grupo.archivo()));
                zip.write(ExcelDinersSintetico.escribir(
                        grupo,
                        layouts.liquidacionDiners().campos(),
                        vales,
                        ExcelDinersSintetico.Variante.NORMAL,
                        fechaDePago));
                zip.closeEntry();
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return salida.toByteArray();
    }
}
