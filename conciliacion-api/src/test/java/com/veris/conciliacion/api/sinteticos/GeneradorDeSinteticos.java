package com.veris.conciliacion.api.sinteticos;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * El generador de datos sintéticos de Diners (TSK-040; DEC-059) para las pruebas funcionales. Lo lanza
 * {@code scripts/datos/generar-sinteticos.sh}; nunca corre en la integración continua (SH-05). Todo lo que escribe es
 * inventado: ningún dato real, ningún dato personal.
 *
 * <p>Escribe en la carpeta de salida:
 *
 * <ul>
 *   <li>{@code recepcion/diners/entrega-sintetica-<corte>.zip}: los tres Excel de la semana, como llegan por el SFTP,
 *       sin las copias en TXT, cuyo formato no se ha visto. Sirve de carpeta de recepción
 *       ({@code CONCILIACION_RECEPCION_CARPETA}).
 *   <li>{@code variantes/diners/entrega-sintetica-descuadrada-<corte>.zip}: otra semana con el total de un bloque
 *       descuadrado en un centavo, que se rechaza con el cuadre por bloque (AP-188, añadido b). Está fuera de la
 *       carpeta de recepción: se copia a mano cuando se quiere probar.
 *   <li>{@code reporte-bc/reporte-bc-sintetico-<corte>.xlsx}: las partidas abiertas de BC de esa semana.
 *   <li>{@code casos-<corte>.md}: cada vale y cada partida con su caso y su resultado esperado.
 * </ul>
 *
 * <p>Con los mismos argumentos escribe exactamente los mismos bytes, y un archivo que ya está igual no se vuelve a
 * escribir (SH-02).
 */
public final class GeneradorDeSinteticos {

    /** Lo escrito por el generador. */
    public record Resultado(Path entrega, Path variante, Path reporteBc, Path estadoDeCuenta, Path casos) {}

    private static final Logger LOG = LoggerFactory.getLogger(GeneradorDeSinteticos.class);
    private static final ZoneId ZONA_NEGOCIO = ZoneId.of("America/Guayaquil");
    private static final DateTimeFormatter AAAAMMDD = DateTimeFormatter.BASIC_ISO_DATE;
    /** La entrega llega al SFTP el miércoles siguiente al corte (DIN-01). */
    private static final LocalTime HORA_DE_LLEGADA = LocalTime.of(6, 0);

    private static final long SEMILLA_POR_OMISION = 1L;
    private static final long DESPLAZAMIENTO_VARIANTE = 1_000L;

    private GeneradorDeSinteticos() {}

    /**
     * {@code --config <carpeta>} (por omisión {@code config}), {@code --salida <carpeta>} (obligatoria),
     * {@code --corte <AAAA-MM-DD>} (un martes; por omisión, el último martes en Ecuador) y {@code --semilla <número>}
     * (por omisión 1).
     */
    public static void main(String[] argumentos) {
        Map<String, String> opciones = opciones(argumentos);
        Path salida = Path.of(requerida(opciones, "--salida"));
        LocalDate corte = opciones.containsKey("--corte")
                ? LocalDate.parse(opciones.get("--corte"))
                : LocalDate.now(ZONA_NEGOCIO).with(TemporalAdjusters.previousOrSame(DayOfWeek.TUESDAY));
        long semilla = Long.parseLong(opciones.getOrDefault("--semilla", Long.toString(SEMILLA_POR_OMISION)));
        Resultado resultado = generar(Path.of(opciones.getOrDefault("--config", "config")), salida, corte, semilla);
        LOG.info(
                "Sintéticos de Diners del corte {} (semilla {}): {}, {}, {}, {} y {}",
                corte,
                semilla,
                resultado.entrega(),
                resultado.variante(),
                resultado.reporteBc(),
                resultado.estadoDeCuenta(),
                resultado.casos());
    }

    public static Resultado generar(Path config, Path salida, LocalDate corte, long semilla) {
        LayoutsDelRepositorio layouts = LayoutsDelRepositorio.leer(config);
        EscenarioDiners escenario = EscenarioDiners.crear(corte, semilla);
        EscenarioDiners otraSemana = EscenarioDiners.crear(corte, semilla + DESPLAZAMIENTO_VARIANTE);
        String fecha = corte.format(AAAAMMDD);

        Path entrega = escribir(
                salida.resolve("recepcion").resolve("diners").resolve("entrega-sintetica-" + fecha + ".zip"),
                zip(layouts, escenario, ExcelDinersSintetico.Variante.NORMAL, corte));
        Path variante = escribir(
                salida.resolve("variantes")
                        .resolve("diners")
                        .resolve("entrega-sintetica-descuadrada-" + fecha + ".zip"),
                zip(layouts, otraSemana, new ExcelDinersSintetico.Variante(false, true), corte));
        Path reporte = escribir(
                salida.resolve("reporte-bc").resolve("reporte-bc-sintetico-" + fecha + ".xlsx"),
                ReporteBcSintetico.escribir(layouts.reporteBc().campos(), escenario.partidas()));
        // El estado de cuenta del banco receptor de la semana, con el layout del pack común (AP-226,
        // AP-233)
        Path estadoDeCuenta = escribir(
                salida.resolve("estado-cuenta").resolve("estado-cuenta-sintetico-" + fecha + ".xlsx"),
                EstadoCuentaSintetico.escribir(escenario));
        Path casos = escribir(
                salida.resolve("casos-" + fecha + ".md"),
                ManifiestoDeCasos.escribir(escenario, semilla).getBytes(StandardCharsets.UTF_8));
        return new Resultado(entrega, variante, reporte, estadoDeCuenta, casos);
    }

    /** Los tres Excel en un ZIP, con la fecha de llegada fija para que el ZIP no cambie entre ejecuciones. */
    /**
     * Los tres Excel de una entrega, por su nombre, sin escribir nada en disco: para las pruebas que necesitan una
     * liquidación que se pueda leer. Con otra semilla, otro contenido y otra huella.
     */
    public static Map<String, byte[]> excelesDeLaEntrega(Path config, LocalDate corte, long semilla) {
        return exceles(
                LayoutsDelRepositorio.leer(config),
                EscenarioDiners.crear(corte, semilla),
                ExcelDinersSintetico.Variante.NORMAL);
    }

    /**
     * La entrega de un corte y una semilla con un vale que no cumple DIN-14: el primer vale exacto lleva un centavo más
     * de comisión, también en el total de su bloque, que así sigue cuadrando (AP-293, D-P2 a). Lo demás, igual.
     */
    public static byte[] entregaConUnValeQueNoCumpleLasFormulas(Path config, LocalDate corte, long semilla) {
        EscenarioDiners escenario = EscenarioDiners.crear(corte, semilla);
        ValeSintetico objetivo = valeQueNoCumpleLasFormulas(escenario);
        List<ValeSintetico> vales = escenario.vales().stream()
                .map(vale -> vale == objetivo ? conUnCentavoMasDeComision(vale) : vale)
                .toList();
        return zip(
                LayoutsDelRepositorio.leer(config),
                new EscenarioDiners(escenario.corte(), vales, escenario.partidas()),
                ExcelDinersSintetico.Variante.NORMAL,
                corte);
    }

    /** El voucher del vale que no cumple DIN-14 en {@link #entregaConUnValeQueNoCumpleLasFormulas}. */
    public static String voucherQueNoCumpleLasFormulas(LocalDate corte, long semilla) {
        return valeQueNoCumpleLasFormulas(EscenarioDiners.crear(corte, semilla)).voucher();
    }

    private static ValeSintetico valeQueNoCumpleLasFormulas(EscenarioDiners escenario) {
        return escenario.vales().stream()
                .filter(vale -> vale.caso() == CasoSintetico.EXACTO && !vale.rechazado())
                .findFirst()
                .orElseThrow();
    }

    private static ValeSintetico conUnCentavoMasDeComision(ValeSintetico vale) {
        return new ValeSintetico(
                vale.grupo(),
                vale.marca(),
                vale.bloque(),
                vale.liquidacion(),
                vale.lote(),
                vale.voucher(),
                vale.autorizacion(),
                vale.fechaVale(),
                vale.total(),
                vale.comision().add(new BigDecimal("0.01")),
                vale.valorPago(),
                vale.retencionIva(),
                vale.retencionRenta(),
                vale.cuotas(),
                vale.rechazado(),
                vale.caso());
    }

    /** El reporte de BC de la entrega de un corte y una semilla, sin escribir nada en disco: para las pruebas. */
    public static byte[] reporteBcDeLaEntrega(Path config, LocalDate corte, long semilla) {
        return ReporteBcSintetico.escribir(
                LayoutsDelRepositorio.leer(config).reporteBc().campos(),
                EscenarioDiners.crear(corte, semilla).partidas());
    }

    /** El reporte de BC de la misma entrega después de que caja registró lo que faltaba, para el reproceso. */
    public static byte[] reporteBcConElRegistroDeCaja(Path config, LocalDate corte, long semilla) {
        return ReporteBcSintetico.escribir(
                LayoutsDelRepositorio.leer(config).reporteBc().campos(),
                EscenarioDiners.crear(corte, semilla).partidasConElRegistroDeCaja());
    }

    /** Lo mismo, pero con otra autorización en lo que caja registró: solo lo cruza el segundo nivel (AP-261). */
    public static byte[] reporteBcConElRegistroDeCajaYOtraAutorizacion(Path config, LocalDate corte, long semilla) {
        return ReporteBcSintetico.escribir(
                LayoutsDelRepositorio.leer(config).reporteBc().campos(),
                EscenarioDiners.crear(corte, semilla).partidasConElRegistroDeCajaYOtraAutorizacion());
    }

    /**
     * El reporte de BC de la entrega con dos novedades de caja: una autorización mal digitada y una línea repetida
     * (AP-261).
     */
    public static byte[] reporteBcConNovedadesDeCaja(Path config, LocalDate corte, long semilla) {
        return ReporteBcSintetico.escribir(
                LayoutsDelRepositorio.leer(config).reporteBc().campos(),
                EscenarioDiners.crear(corte, semilla).partidasConNovedadesDeCaja());
    }

    /**
     * El reporte de la entrega con otra cuenta por cobrar para un vale exacto, con sus llaves y otro importe: dos
     * candidatas y solo una con su importe (AP-266).
     */
    public static byte[] reporteBcConOtraDeOtroImporte(Path config, LocalDate corte, long semilla) {
        return ReporteBcSintetico.escribir(
                LayoutsDelRepositorio.leer(config).reporteBc().campos(),
                EscenarioDiners.crear(corte, semilla).partidasConOtraDeOtroImporte());
    }

    /** El reporte de la entrega con un vale exacto registrado unos días después (AP-402). */
    public static byte[] reporteBcConOtraFecha(Path config, LocalDate corte, long semilla, int dias) {
        return ReporteBcSintetico.escribir(
                LayoutsDelRepositorio.leer(config).reporteBc().campos(),
                EscenarioDiners.crear(corte, semilla).partidasConOtraFecha(dias));
    }

    /** El reporte de la entrega con un vale exacto registrado en dos líneas que suman su importe (AP-364). */
    public static byte[] reporteBcConUnaEnVariasLineas(Path config, LocalDate corte, long semilla) {
        return ReporteBcSintetico.escribir(
                LayoutsDelRepositorio.leer(config).reporteBc().campos(),
                EscenarioDiners.crear(corte, semilla).partidasConUnaEnVariasLineas());
    }

    /** El reporte de la entrega con una cuenta por cobrar parecida para un vale sin registro (AP-276). */
    public static byte[] reporteBcConUnaParecida(Path config, LocalDate corte, long semilla) {
        return ReporteBcSintetico.escribir(
                LayoutsDelRepositorio.leer(config).reporteBc().campos(),
                EscenarioDiners.crear(corte, semilla).partidasConUnaParecida());
    }

    /** Lo mismo, con otra cuenta por cobrar candidata para el vale de la autorización mal digitada (AP-264). */
    public static byte[] reporteBcConNovedadesDeCajaYOtraCandidata(Path config, LocalDate corte, long semilla) {
        return ReporteBcSintetico.escribir(
                LayoutsDelRepositorio.leer(config).reporteBc().campos(),
                EscenarioDiners.crear(corte, semilla).partidasConNovedadesDeCajaYOtraCandidata());
    }

    /**
     * La fecha de pago de las liquidaciones de la entrega de un corte: la de su registro de cabecera y la de su crédito
     * en el estado de cuenta sintético (AP-285).
     */
    public static LocalDate fechaDePago(LocalDate corte) {
        return EscenarioDiners.fechaDePago(corte);
    }

    /** El estado de cuenta sintético del banco receptor para la entrega de un corte y una semilla (AP-226). */
    public static byte[] estadoDeCuentaDeLaEntrega(LocalDate corte, long semilla) {
        return EstadoCuentaSintetico.escribir(EscenarioDiners.crear(corte, semilla));
    }

    /** El estado de cuenta de la entrega con la segunda liquidación también exacta: dos que cuadran (AP-372). */
    public static byte[] estadoDeCuentaSinDiferencia(LocalDate corte, long semilla) {
        return EstadoCuentaSintetico.sinDiferencia(EscenarioDiners.crear(corte, semilla));
    }

    /**
     * Un segundo estado de cuenta con el pago de la tercera liquidación partido en dos depósitos, que juntos suman lo
     * que se debía pagar (AP-296).
     */
    public static byte[] estadoDeCuentaConPagoPartido(LocalDate corte, long semilla) {
        return EstadoCuentaSintetico.pagoPartido(EscenarioDiners.crear(corte, semilla));
    }

    /** Lo que el liquidador deposita por cada liquidación de la entrega, por número de liquidación (DIN-15). */
    public static Map<String, BigDecimal> valorDepositadoPorLiquidacion(LocalDate corte, long semilla) {
        return EstadoCuentaSintetico.depositadoPorLiquidacion(EscenarioDiners.crear(corte, semilla));
    }

    private static Map<String, byte[]> exceles(
            LayoutsDelRepositorio layouts, EscenarioDiners escenario, ExcelDinersSintetico.Variante variante) {
        Map<String, byte[]> exceles = new LinkedHashMap<>();
        for (GrupoDiners grupo : GrupoDiners.values()) {
            // La cabecera repetida va en el de Visa, que tiene dos bloques (DIN-10)
            ExcelDinersSintetico.Variante delGrupo =
                    grupo == GrupoDiners.ID ? new ExcelDinersSintetico.Variante(true, false) : variante;
            exceles.put(
                    grupo.archivo(),
                    ExcelDinersSintetico.escribir(
                            grupo,
                            layouts.liquidacionDiners().campos(),
                            escenario.vales(),
                            delGrupo,
                            escenario.fechaDePago()));
        }
        return exceles;
    }

    private static byte[] zip(
            LayoutsDelRepositorio layouts,
            EscenarioDiners escenario,
            ExcelDinersSintetico.Variante variante,
            LocalDate corte) {
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(salida)) {
            for (Map.Entry<String, byte[]> excel :
                    exceles(layouts, escenario, variante).entrySet()) {
                ZipEntry miembro = new ZipEntry(excel.getKey());
                miembro.setTimeLocal(corte.plusDays(1).atTime(HORA_DE_LLEGADA));
                zip.putNextEntry(miembro);
                zip.write(excel.getValue());
                zip.closeEntry();
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return salida.toByteArray();
    }

    /**
     * Escribe con un nombre oculto y lo renombra al final, para que la recepción nunca lea un archivo a medias. Si ya
     * está igual, no lo toca.
     */
    private static Path escribir(Path destino, byte[] contenido) {
        try {
            Files.createDirectories(destino.getParent());
            if (Files.isRegularFile(destino) && Arrays.equals(Files.readAllBytes(destino), contenido)) {
                return destino;
            }
            Path temporal = destino.resolveSibling("." + destino.getFileName() + ".escribiendo");
            Files.write(temporal, contenido);
            Files.move(temporal, destino, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            return destino;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Map<String, String> opciones(String[] argumentos) {
        if (argumentos.length % 2 != 0) {
            throw new IllegalArgumentException("Cada opción lleva su valor: --opcion valor");
        }
        Map<String, String> opciones = new LinkedHashMap<>();
        List<String> validas = List.of("--config", "--salida", "--corte", "--semilla");
        for (int i = 0; i < argumentos.length; i += 2) {
            if (!validas.contains(argumentos[i])) {
                throw new IllegalArgumentException("Opción desconocida: " + argumentos[i] + "; válidas: " + validas);
            }
            opciones.put(argumentos[i], argumentos[i + 1]);
        }
        return opciones;
    }

    private static String requerida(Map<String, String> opciones, String nombre) {
        String valor = opciones.get(nombre);
        if (valor == null || valor.isBlank()) {
            throw new IllegalArgumentException("Falta " + nombre);
        }
        return valor;
    }
}
