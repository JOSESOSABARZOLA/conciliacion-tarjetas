package com.veris.conciliacion.api.sinteticos;

import com.veris.conciliacion.core.pack.LayoutDelPack.CampoDelLayout;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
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

    /**
     * Un número de liquidación llega una sola vez (LiquidacionService): cada corte numera las suyas desde su propio
     * millar, contado en semanas desde este martes. Una entrega tiene como mucho 189 bloques, uno por liquidación.
     */
    private static final LocalDate PRIMER_CORTE = LocalDate.of(2020, 1, 7);

    private static final int LIQUIDACIONES_POR_CORTE = 1_000;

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
     * Cómo es la entrega, para las pruebas de volumen de PROMPT 22.2 ({@link GeneradorDeVolumen}).
     *
     * @param partidasRepetidas cuántas partidas de vales se repiten en el reporte con otro asiento: mismas llaves y
     *     mismo valor, como en el caso {@link CasoSintetico#COLISION}
     * @param variante la de los tres Excel de la entrega
     * @param camposQueFaltan los destinos de los campos del reporte que no se escriben: llega con otra cabecera
     * @param comoLaReal si el ZIP trae también lo que trae la entrega real y no se procesa (AP-388): el Excel de DI y una
     *     copia en texto de cada Excel
     */
    record Forma(
            int vales,
            int valesConPartida,
            int partidasSinVale,
            int partidasRepetidas,
            ExcelDinersSintetico.Variante variante,
            Set<String> camposQueFaltan,
            boolean comoLaReal) {

        Forma(
                int vales,
                int valesConPartida,
                int partidasSinVale,
                int partidasRepetidas,
                ExcelDinersSintetico.Variante variante,
                Set<String> camposQueFaltan) {
            this(vales, valesConPartida, partidasSinVale, partidasRepetidas, variante, camposQueFaltan, false);
        }

        Forma {
            if (partidasRepetidas > valesConPartida) {
                throw new IllegalArgumentException("Solo se repiten partidas de vales que tienen la suya");
            }
            camposQueFaltan = Set.copyOf(camposQueFaltan);
        }
    }

    /**
     * @param vales cuántos vales, repartidos entre los tres archivos en bloques de mil
     * @param valesConPartida cuántos tienen su partida en el reporte, con sus mismas llaves, su valor y su fecha
     * @param partidasSinVale cuántas partidas más trae el reporte, sin vale en la entrega
     */
    public static Entrega generar(
            Path config, LocalDate corte, long semilla, int vales, int valesConPartida, int partidasSinVale) {
        return generar(
                config,
                corte,
                semilla,
                new Forma(vales, valesConPartida, partidasSinVale, 0, ExcelDinersSintetico.Variante.NORMAL, Set.of()));
    }

    /**
     * Lo mismo, con el ZIP como llega de verdad (AP-389): los cuatro Excel, DI incluido aunque no se procese, y la copia
     * en texto de cada uno. Los vales y el reporte son los mismos que con el otro método.
     */
    public static Entrega generarComoLaReal(
            Path config, LocalDate corte, long semilla, int vales, int valesConPartida, int partidasSinVale) {
        return generar(
                config,
                corte,
                semilla,
                new Forma(
                        vales,
                        valesConPartida,
                        partidasSinVale,
                        0,
                        ExcelDinersSintetico.Variante.NORMAL,
                        Set.of(),
                        true));
    }

    /** Lo mismo con otra forma. Sin repetidas ni variantes, salen los mismos bytes que con el otro método. */
    static Entrega generar(Path config, LocalDate corte, long semilla, Forma forma) {
        LayoutsDelRepositorio layouts = LayoutsDelRepositorio.leer(config);
        Random azar = new Random(semilla);
        int vales = forma.vales();
        List<ValeSintetico> todos = vales(corte, vales, azar, PRIMER_VOUCHER);
        List<PartidaBcSintetica> partidas = new ArrayList<>();
        for (int i = 0; i < forma.valesConPartida(); i++) {
            // Uno de cada tres vales es de cada archivo: se toman salteados para que todos tengan partidas
            partidas.add(partida(todos.get(salteado(i, vales)), partidas.size()));
        }
        for (int i = 0; i < forma.partidasRepetidas(); i++) {
            // La partida de un vale que ya tiene la suya, otra vez: el cruce encuentra dos iguales
            partidas.add(partida(todos.get(salteado(i, vales)), partidas.size()));
        }
        for (int i = 0; i < forma.partidasSinVale(); i++) {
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
        List<CampoDelLayout> campos = layouts.reporteBc().campos().stream()
                .filter(campo -> !forma.camposQueFaltan().contains(campo.destino()))
                .toList();
        return new Entrega(
                zip(layouts, todos, EscenarioDiners.fechaDePago(corte), forma.variante(), forma.comoLaReal()),
                ReporteBcSintetico.escribirEnFlujo(campos, partidas),
                vales,
                forma.valesConPartida(),
                partidas.size());
    }

    /**
     * Varias entregas de cortes distintos y un solo reporte con las cuentas por cobrar de todas, para las corridas a la
     * vez de la campaña 4 del PROMPT 22.2 (VOL-16; AP-345): el reporte vigente es uno solo para todos los cortes. Cada
     * corte numera sus vales desde otro número, para que un vale no encuentre la partida de otro corte.
     *
     * @param entregas los ZIP, en el orden de los cortes
     * @param reporteBc el reporte con las partidas de todos los cortes y las partidas sin vale una sola vez
     */
    public record Varias(
            List<byte[]> entregas, byte[] reporteBc, int valesPorCorte, int conPartidaPorCorte, int partidas) {
        public Varias {
            entregas = List.copyOf(entregas);
        }
    }

    /**
     * @param valesPorCorte cuántos vales tiene cada entrega
     * @param conPartidaPorCorte cuántos de los vales de cada corte tienen su partida en el reporte
     * @param partidasSinVale cuántas partidas más trae el reporte, sin vale en ninguna entrega
     */
    public static Varias generarVarias(
            Path config,
            List<LocalDate> cortes,
            long semilla,
            int valesPorCorte,
            int conPartidaPorCorte,
            int partidasSinVale) {
        if ((long) PRIMER_VOUCHER + (long) cortes.size() * valesPorCorte > PRIMER_VOUCHER_SIN_VALE) {
            throw new IllegalArgumentException("Los vales de todos los cortes no caben antes de las partidas sin vale");
        }
        LayoutsDelRepositorio layouts = LayoutsDelRepositorio.leer(config);
        Random azar = new Random(semilla);
        List<byte[]> entregas = new ArrayList<>();
        List<PartidaBcSintetica> partidas = new ArrayList<>();
        for (int n = 0; n < cortes.size(); n++) {
            LocalDate corte = cortes.get(n);
            List<ValeSintetico> todos = vales(corte, valesPorCorte, azar, PRIMER_VOUCHER + n * valesPorCorte);
            for (int i = 0; i < conPartidaPorCorte; i++) {
                partidas.add(partida(todos.get(salteado(i, valesPorCorte)), partidas.size()));
            }
            entregas.add(zip(
                    layouts, todos, EscenarioDiners.fechaDePago(corte), ExcelDinersSintetico.Variante.NORMAL, false));
        }
        LocalDate primero = cortes.getFirst();
        for (int i = 0; i < partidasSinVale; i++) {
            partidas.add(new PartidaBcSintetica(
                    Integer.toString(PRIMER_LOTE - 1 - i % VALES_POR_BLOQUE),
                    Integer.toString(PRIMER_VOUCHER_SIN_VALE + i),
                    Integer.toString(PRIMERA_AUTORIZACION + azar.nextInt(AUTORIZACIONES)),
                    asiento(partidas.size()),
                    EscenarioDiners.PERFIL_DINERS,
                    importe(azar),
                    primero.minusDays(DIAS_DE_LA_SEMANA),
                    EscenarioDiners.CUENTA_DINERS,
                    CasoSintetico.PARTIDA_SIN_VALE));
        }
        return new Varias(
                entregas,
                ReporteBcSintetico.escribirEnFlujo(layouts.reporteBc().campos(), partidas),
                valesPorCorte,
                conPartidaPorCorte,
                partidas.size());
    }

    /** Recorre los vales salteando de archivo en archivo: el 0 del primero, el 0 del segundo, el 0 del tercero… */
    private static int salteado(int orden, int vales) {
        int archivos = GrupoDiners.values().length;
        int porArchivo = vales / archivos;
        return orden % archivos * porArchivo + orden / archivos;
    }

    private static List<ValeSintetico> vales(LocalDate corte, int vales, Random azar, int primerVoucher) {
        GrupoDiners[] grupos = GrupoDiners.values();
        if (vales % (grupos.length * VALES_POR_BLOQUE) != 0) {
            throw new IllegalArgumentException("Los vales se reparten en bloques de " + VALES_POR_BLOQUE + " entre "
                    + grupos.length + " archivos");
        }
        List<ValeSintetico> todos = new ArrayList<>(vales);
        int porArchivo = vales / grupos.length;
        int primeraLiquidacion = PRIMERA_LIQUIDACION
                + Math.toIntExact(ChronoUnit.WEEKS.between(PRIMER_CORTE, corte)) * LIQUIDACIONES_POR_CORTE;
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
                        Integer.toString(primeraLiquidacion + bloques),
                        Integer.toString(PRIMER_LOTE + bloques),
                        Integer.toString(primerVoucher + todos.size()),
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

    private static byte[] zip(
            LayoutsDelRepositorio layouts,
            List<ValeSintetico> vales,
            LocalDate fechaDePago,
            ExcelDinersSintetico.Variante variante,
            boolean comoLaReal) {
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        List<CampoDelLayout> campos = layouts.liquidacionDiners().campos();
        try (ZipOutputStream zip = new ZipOutputStream(salida)) {
            for (GrupoDiners grupo : GrupoDiners.values()) {
                byte[] excel = ExcelDinersSintetico.escribir(grupo, campos, vales, variante, fechaDePago);
                miembro(zip, grupo.archivo(), excel);
                if (comoLaReal) {
                    byte[] texto = ExcelDinersSintetico.escribirTexto(grupo, campos, vales, variante, fechaDePago);
                    miembro(zip, copiaEnTexto(grupo.archivo()), texto);
                    if (grupo == GrupoDiners.DC) {
                        // DI repite lo de Discover que ya trae DC y la aplicación no lo procesa (AP-253): basta su
                        // tamaño
                        String di = grupo.archivo().replace("_DC.", "_DI.");
                        miembro(zip, di, excel);
                        miembro(zip, copiaEnTexto(di), texto);
                    }
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return salida.toByteArray();
    }

    private static void miembro(ZipOutputStream zip, String nombre, byte[] contenido) throws IOException {
        zip.putNextEntry(new ZipEntry(nombre));
        zip.write(contenido);
        zip.closeEntry();
    }

    private static String copiaEnTexto(String excel) {
        return excel.substring(0, excel.lastIndexOf('.')) + ".TXT";
    }
}
