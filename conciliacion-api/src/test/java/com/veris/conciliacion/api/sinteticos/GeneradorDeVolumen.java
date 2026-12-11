package com.veris.conciliacion.api.sinteticos;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Los archivos sintéticos de las pruebas de volumen (PROMPT 22.2; AP-335): una entrega de Diners y su reporte de cuentas
 * por cobrar del tamaño que se pida, en seis escenarios, con un manifiesto de lo que trae cada uno. Solo escribe en
 * disco: no toca ninguna base de datos. Todo es inventado; con la misma semilla salen los mismos vales y partidas.
 *
 * <p>El tamaño son las filas de datos del reporte, sin la cabecera. La entrega lleva el múltiplo de 3.000 vales más
 * cercano por debajo (tres Excel en bloques de mil), y dos de cada tres vales tienen su partida.
 */
public final class GeneradorDeVolumen {

    private static final Logger LOG = LoggerFactory.getLogger(GeneradorDeVolumen.class);
    private static final ZoneId ZONA_NEGOCIO = ZoneId.of("America/Guayaquil");
    private static final DateTimeFormatter AAAAMMDD = DateTimeFormatter.BASIC_ISO_DATE;
    private static final Locale ESPANOL = Locale.forLanguageTag("es-EC");

    /** Tres Excel en bloques de mil vales (VolumenSintetico). */
    private static final int VALES_POR_ENTREGA_MINIMA = 3_000;

    /** El campo del reporte que no se escribe en {@link Escenario#SIN_COLUMNA}. */
    private static final String CAMPO_QUE_FALTA = "voucher";

    /** Una de cada diez partidas de vales se repite en {@link Escenario#REPETIDAS}. */
    private static final int UNA_DE_CADA = 10;

    /** Los de {@code .env.example}: filas por hoja con la cabecera (SEC-052) y bytes por archivo (DEC-014). */
    private static final int LIMITE_DE_FILAS = 65_536;

    private static final long TAMANO_MAXIMO = 20_971_520L;
    private static final int FILAS_POR_OMISION = 10_000;
    private static final long SEMILLA_POR_OMISION = 1L;

    private GeneradorDeVolumen() {}

    /**
     * Lo que trae cada escenario y lo que se espera de él según la regla que se cita. Lo que pasa de verdad lo dice la
     * medición: el manifiesto no lo da por comprobado.
     */
    public enum Escenario {
        VALIDO(
                "Dos de cada tres vales tienen su partida, con sus llaves y su valor; las demás partidas no tienen vale",
                "La entrega y el reporte se validan y se cargan; la corrida concilia los vales con partida"
                        + " (CP-019-01-2)"),
        REPETIDAS(
                "Como el válido, y una de cada diez partidas de vales se repite con otro asiento: mismas llaves y mismo"
                        + " valor",
                "Los vales de las partidas repetidas quedan en error COLISION (caso COLISION de TSK-040)"),
        DESCUADRADO(
                "Como el válido, con el total del primer bloque de cada Excel de la entrega un centavo por encima de su"
                        + " detalle",
                "Los tres Excel de la entrega se rechazan con su motivo (CP-016-03-2)"),
        SIN_COLUMNA(
                "Como el válido, con el reporte sin la columna del voucher",
                "El reporte se rechaza al validar, con su motivo (CA-015-03)"),
        EN_EL_LIMITE(
                "Como el válido, con el reporte en el límite exacto de filas, contando la cabecera",
                "El reporte se acepta (SEC-052)"),
        SOBRE_EL_LIMITE(
                "Como el válido, con el reporte una fila por encima del límite",
                "El reporte se rechaza por el límite de filas (SEC-052; REN-06)");

        private final String contenido;
        private final String esperado;

        Escenario(String contenido, String esperado) {
            this.contenido = contenido;
            this.esperado = esperado;
        }

        public String carpeta() {
            return name().toLowerCase(Locale.ROOT).replace('_', '-');
        }
    }

    /**
     * Lo que se pide.
     *
     * @param filas las filas de datos del reporte; en los escenarios del límite, las da {@code limiteDeFilas}
     * @param limiteDeFilas el límite de filas por hoja que tiene la aplicación, con la cabecera
     * @param tamanoMaximo el tamaño máximo de un archivo que tiene la aplicación, en bytes
     */
    public record Pedido(
            Escenario escenario, int filas, LocalDate corte, long semilla, int limiteDeFilas, long tamanoMaximo) {}

    /** Lo escrito, y cuántos vales y partidas trae. */
    public record Archivos(
            Path entrega,
            Path reporteBc,
            Path manifiesto,
            int vales,
            int valesConPartida,
            int partidas,
            int repetidas) {}

    /**
     * {@code --salida <carpeta>} (obligatoria), {@code --escenario <nombre>} (uno de {@link Escenario} o
     * {@code todos}; por omisión {@code VALIDO}), {@code --filas <n>} (por omisión 10.000), {@code --config <carpeta>}
     * (por omisión {@code config}), {@code --corte <AAAA-MM-DD>} (por omisión, el último martes en Ecuador),
     * {@code --semilla <n>} (por omisión 1), {@code --limite-filas <n>} y {@code --tamano-maximo <bytes>} (por omisión,
     * los de {@code .env.example}).
     */
    public static void main(String[] argumentos) {
        Map<String, String> opciones = opciones(argumentos);
        Path config = Path.of(opciones.getOrDefault("--config", "config"));
        Path salida = Path.of(requerida(opciones, "--salida"));
        String pedido = opciones.getOrDefault("--escenario", Escenario.VALIDO.name());
        List<Escenario> escenarios = "todos".equalsIgnoreCase(pedido)
                ? List.of(Escenario.values())
                : List.of(Escenario.valueOf(pedido.toUpperCase(Locale.ROOT).replace('-', '_')));
        for (Escenario escenario : escenarios) {
            Archivos archivos = generar(
                    config,
                    salida,
                    new Pedido(
                            escenario,
                            entero(opciones, "--filas", FILAS_POR_OMISION),
                            opciones.containsKey("--corte")
                                    ? LocalDate.parse(opciones.get("--corte"))
                                    : LocalDate.now(ZONA_NEGOCIO)
                                            .with(TemporalAdjusters.previousOrSame(DayOfWeek.TUESDAY)),
                            Long.parseLong(opciones.getOrDefault("--semilla", Long.toString(SEMILLA_POR_OMISION))),
                            entero(opciones, "--limite-filas", LIMITE_DE_FILAS),
                            Long.parseLong(opciones.getOrDefault("--tamano-maximo", Long.toString(TAMANO_MAXIMO)))));
            LOG.info(
                    "Volumen sintético {}: {} vales y {} partidas en {}",
                    escenario,
                    archivos.vales(),
                    archivos.partidas(),
                    archivos.manifiesto().getParent());
        }
    }

    public static Archivos generar(Path config, Path salida, Pedido pedido) {
        Escenario escenario = pedido.escenario();
        int partidas = switch (escenario) {
            case EN_EL_LIMITE -> pedido.limiteDeFilas() - 1;
            case SOBRE_EL_LIMITE -> pedido.limiteDeFilas();
            default -> pedido.filas();
        };
        if (partidas < VALES_POR_ENTREGA_MINIMA) {
            throw new IllegalArgumentException("El reporte necesita al menos " + VALES_POR_ENTREGA_MINIMA
                    + " filas: la entrega mínima es de " + VALES_POR_ENTREGA_MINIMA + " vales");
        }
        int vales = partidas / VALES_POR_ENTREGA_MINIMA * VALES_POR_ENTREGA_MINIMA;
        int valesConPartida = vales * 2 / 3;
        int repetidas = escenario == Escenario.REPETIDAS ? valesConPartida / UNA_DE_CADA : 0;
        VolumenSintetico.Forma forma = new VolumenSintetico.Forma(
                vales,
                valesConPartida,
                partidas - valesConPartida - repetidas,
                repetidas,
                new ExcelDinersSintetico.Variante(false, escenario == Escenario.DESCUADRADO),
                escenario == Escenario.SIN_COLUMNA ? Set.of(CAMPO_QUE_FALTA) : Set.of());
        VolumenSintetico.Entrega entrega = VolumenSintetico.generar(config, pedido.corte(), pedido.semilla(), forma);

        String fecha = pedido.corte().format(AAAAMMDD);
        Path carpeta = salida.resolve(escenario.carpeta() + "-" + partidas);
        Path zip = escribir(carpeta.resolve("entrega-volumen-" + fecha + ".zip"), entrega.zip());
        Path reporte = escribir(carpeta.resolve("reporte-bc-volumen-" + fecha + ".xlsx"), entrega.reporteBc());
        Archivos archivos = new Archivos(
                zip, reporte, carpeta.resolve("manifiesto.md"), vales, valesConPartida, entrega.partidas(), repetidas);
        escribir(archivos.manifiesto(), manifiesto(pedido, archivos).getBytes(StandardCharsets.UTF_8));
        return archivos;
    }

    private static String manifiesto(Pedido pedido, Archivos archivos) {
        Escenario escenario = pedido.escenario();
        long bytesEntrega = bytes(archivos.entrega());
        long bytesReporte = bytes(archivos.reporteBc());
        StringBuilder texto = new StringBuilder();
        texto.append("# Datos sintéticos de volumen: ").append(escenario).append("\n\n");
        texto.append("Generados por `GeneradorDeVolumen` (PROMPT 22.2; AP-335). Todo es inventado: ningún dato real")
                .append(" ni personal. Lo esperado es lo que dice la regla citada; lo confirma o lo corrige la")
                .append(" medición.\n\n");
        texto.append("| Campo | Valor |\n|---|---|\n");
        fila(texto, "Escenario", escenario.name());
        fila(texto, "Qué trae", escenario.contenido);
        fila(texto, "Lo que se espera", escenario.esperado);
        fila(texto, "Corte", pedido.corte().toString());
        fila(texto, "Semilla", Long.toString(pedido.semilla()));
        fila(texto, "Vales de la entrega", numero(archivos.vales()) + ", en tres Excel 97-2003");
        fila(texto, "Vales con partida", numero(archivos.valesConPartida()));
        fila(texto, "Partidas del reporte", numero(archivos.partidas()) + " filas de datos, más la cabecera");
        fila(texto, "Partidas repetidas", numero(archivos.repetidas()));
        fila(
                texto,
                "Partidas sin vale",
                numero(archivos.partidas() - archivos.valesConPartida() - archivos.repetidas()));
        fila(texto, "Límite de filas con el que se generó", numero(pedido.limiteDeFilas()) + ", con la cabecera");
        fila(texto, "Tamaño de la entrega", numero(bytesEntrega) + " bytes" + aviso(bytesEntrega, pedido));
        fila(texto, "Tamaño del reporte", numero(bytesReporte) + " bytes" + aviso(bytesReporte, pedido));
        return texto.toString();
    }

    private static void fila(StringBuilder texto, String campo, String valor) {
        texto.append("| ").append(campo).append(" | ").append(valor).append(" |\n");
    }

    private static String aviso(long bytes, Pedido pedido) {
        return bytes > pedido.tamanoMaximo()
                ? "; supera el tamaño máximo de " + numero(pedido.tamanoMaximo()) + " bytes y se rechaza por eso"
                : "";
    }

    private static String numero(long valor) {
        return String.format(ESPANOL, "%,d", valor);
    }

    private static long bytes(Path archivo) {
        try {
            return Files.size(archivo);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Path escribir(Path destino, byte[] contenido) {
        try {
            Files.createDirectories(destino.getParent());
            return Files.write(destino, contenido);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Map<String, String> opciones(String[] argumentos) {
        if (argumentos.length % 2 != 0) {
            throw new IllegalArgumentException("Cada opción lleva su valor: --opcion valor");
        }
        List<String> validas = List.of(
                "--config",
                "--salida",
                "--escenario",
                "--filas",
                "--corte",
                "--semilla",
                "--limite-filas",
                "--tamano-maximo");
        Map<String, String> opciones = new LinkedHashMap<>();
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

    private static int entero(Map<String, String> opciones, String nombre, int porOmision) {
        return Integer.parseInt(opciones.getOrDefault(nombre, Integer.toString(porOmision)));
    }
}
