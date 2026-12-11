package com.veris.conciliacion.api.sinteticos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.veris.conciliacion.api.integracion.ConfiguracionDePrueba;
import com.veris.conciliacion.api.sinteticos.GeneradorDeVolumen.Archivos;
import com.veris.conciliacion.api.sinteticos.GeneradorDeVolumen.Escenario;
import com.veris.conciliacion.api.sinteticos.GeneradorDeVolumen.Pedido;
import com.veris.conciliacion.core.pack.LayoutDelPack.CampoDelLayout;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.util.NumberToTextConverter;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;

/**
 * El generador de las pruebas de volumen (PROMPT 22.2; AP-335), probado solo con el tamaño mínimo: 3.000 filas, y un
 * límite de 3.001 en los escenarios del límite. Lo que hace la aplicación con estos archivos lo mide la campaña.
 */
@DisplayName("Generador de datos sintéticos de volumen (PROMPT 22.2; AP-335)")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class GeneradorDeVolumenTest {

    private static final Path CONFIG = Path.of(ConfiguracionDePrueba.RUTA_PACKS);
    private static final LocalDate CORTE = LocalDate.of(2026, 11, 24);
    private static final long SEMILLA = 7L;
    private static final int FILAS = 3_000;
    private static final int LIMITE = 3_001;
    private static final long TAMANO_MAXIMO = 20_971_520L;
    private static final List<String> EXCELES =
            List.of("LIQUIDADOS_DC.XLS", "LIQUIDADOS_ID.XLS", "LIQUIDADOS_IDMC.XLS");
    private static final String TIPO_DETALLE = "2";
    private static final String TIPO_TOTAL = "3";
    private static final DataFormatter FORMATO = new DataFormatter();

    @TempDir
    private static Path salida;

    private LayoutsDelRepositorio layouts;
    private Archivos valido;
    private List<List<String>> reporteValido;

    /** El escenario válido, con el que se comparan los demás, se genera y se lee una sola vez. */
    @BeforeAll
    void generarElValido() throws IOException {
        layouts = LayoutsDelRepositorio.leer(CONFIG);
        valido = generar(Escenario.VALIDO, FILAS);
        reporteValido = filas(valido);
    }

    @Test
    @DisplayName("AP-335 El válido trae el reporte con las filas pedidas, la entrega en tres Excel y su manifiesto")
    void valido() throws IOException {
        assertThat(reporteValido).hasSize(FILAS + 1);
        assertThat(miembros(valido.entrega()).keySet()).containsExactlyElementsOf(EXCELES);
        assertThat(valido.vales()).isEqualTo(FILAS);
        assertThat(valido.valesConPartida()).isEqualTo(2_000);
        assertThat(valido.partidas()).isEqualTo(FILAS);
        assertThat(valido.manifiesto().getParent().getFileName()).hasToString("valido-3000");
        assertThat(Files.readString(valido.manifiesto()))
                .contains("| Escenario | VALIDO |")
                .contains("| Partidas del reporte | 3.000 filas de datos, más la cabecera |")
                .contains("ningún dato real");
    }

    @Test
    @DisplayName("AP-335 El de repetidas repite una de cada diez partidas de vales con sus llaves y su valor, sin"
            + " cambiar el total de filas")
    void repetidas() throws IOException {
        Archivos repetidas = generar(Escenario.REPETIDAS, FILAS);
        List<List<String>> reporte = filas(repetidas);

        assertThat(repetidas.repetidas()).isEqualTo(200);
        assertThat(reporte).hasSize(FILAS + 1);
        assertThat(llavesRepetidas(reporte)).isEqualTo(200);
        assertThat(llavesRepetidas(reporteValido)).isZero();
    }

    @Test
    @DisplayName("AP-335 El descuadrado sube un centavo el total del primer bloque de cada Excel; el válido cuadra")
    void descuadrado() throws IOException {
        Map<String, byte[]> descuadrados =
                miembros(generar(Escenario.DESCUADRADO, FILAS).entrega());
        Map<String, byte[]> validos = miembros(valido.entrega());

        for (String archivo : EXCELES) {
            assertThat(descuadreDelPrimerBloque(descuadrados.get(archivo)))
                    .as(archivo)
                    .isEqualByComparingTo("0.01");
            assertThat(descuadreDelPrimerBloque(validos.get(archivo)))
                    .as(archivo)
                    .isEqualByComparingTo("0");
        }
    }

    @Test
    @DisplayName("AP-335 El de estructura incorrecta trae el reporte sin la columna del voucher")
    void sinColumna() throws IOException {
        String voucher = columnaDelReporte("voucher");

        assertThat(filas(generar(Escenario.SIN_COLUMNA, FILAS)).getFirst()).doesNotContain(voucher);
        assertThat(reporteValido.getFirst()).contains(voucher);
    }

    @Test
    @DisplayName("AP-335 Los del límite traen el reporte justo en el límite de filas y una por encima, con la cabecera")
    void limite() throws IOException {
        assertThat(filas(generar(Escenario.EN_EL_LIMITE, FILAS))).hasSize(LIMITE);
        assertThat(filas(generar(Escenario.SOBRE_EL_LIMITE, FILAS))).hasSize(LIMITE + 1);
    }

    @Test
    @DisplayName("AP-335 Con menos de 3.000 filas no genera nada: la entrega mínima es de 3.000 vales")
    void minimo() {
        assertThatThrownBy(() -> generar(Escenario.VALIDO, FILAS - 1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("al menos 3000 filas");
    }

    @Test
    @DisplayName("AP-335 Sin repetidas ni variantes, la forma nueva da la misma entrega que la de la medición de"
            + " volumen")
    void mismaEntregaQueLaMedicion() {
        VolumenSintetico.Entrega medicion = VolumenSintetico.generar(CONFIG, CORTE, SEMILLA, FILAS, 2_000, 1_000);
        VolumenSintetico.Entrega forma = VolumenSintetico.generar(
                CONFIG,
                CORTE,
                SEMILLA,
                new VolumenSintetico.Forma(FILAS, 2_000, 1_000, 0, ExcelDinersSintetico.Variante.NORMAL, Set.of()));

        Map<String, byte[]> esperados = miembrosDe(medicion.zip());
        Map<String, byte[]> obtenidos = miembrosDe(forma.zip());
        assertThat(obtenidos.keySet()).containsExactlyElementsOf(esperados.keySet());
        esperados.forEach(
                (nombre, bytes) -> assertThat(obtenidos.get(nombre)).as(nombre).isEqualTo(bytes));
        assertThat(forma.partidas()).isEqualTo(medicion.partidas());
    }

    private Archivos generar(Escenario escenario, int filas) {
        return GeneradorDeVolumen.generar(
                CONFIG,
                salida.resolve(escenario.name() + "-" + filas),
                new Pedido(escenario, filas, CORTE, SEMILLA, LIMITE, TAMANO_MAXIMO));
    }

    /** Las filas del reporte como texto, la cabecera primero: se lee una sola vez por escenario. */
    private static List<List<String>> filas(Archivos archivos) throws IOException {
        List<List<String>> filas = new ArrayList<>();
        try (XSSFWorkbook libro = new XSSFWorkbook(Files.newInputStream(archivos.reporteBc()))) {
            for (Row fila : libro.getSheetAt(0)) {
                List<String> celdas = new ArrayList<>();
                fila.forEach(celda -> celdas.add(FORMATO.formatCellValue(celda)));
                filas.add(celdas);
            }
        }
        return filas;
    }

    /** Cuántas llaves de lote, voucher y valor aparecen más de una vez en el reporte. */
    private long llavesRepetidas(List<List<String>> reporte) {
        List<String> cabecera = reporte.getFirst();
        List<Integer> columnas = List.of(
                cabecera.indexOf(columnaDelReporte("lote")),
                cabecera.indexOf(columnaDelReporte("voucher")),
                cabecera.indexOf(columnaDelReporte("valor_total")));
        Map<String, Integer> veces = new HashMap<>();
        for (List<String> fila : reporte.subList(1, reporte.size())) {
            StringBuilder llave = new StringBuilder();
            columnas.forEach(columna -> llave.append(fila.get(columna)).append('|'));
            veces.merge(llave.toString(), 1, Integer::sum);
        }
        return veces.values().stream().filter(n -> n > 1).count();
    }

    private String columnaDelReporte(String destino) {
        return layouts.reporteBc().campos().stream()
                .filter(campo -> campo.destino().equals(destino))
                .findFirst()
                .flatMap(CampoDelLayout::columna)
                .orElseThrow();
    }

    /** Lo que el total del primer bloque tiene de más sobre la suma de su detalle, en el importe total (EUT7VL). */
    private BigDecimal descuadreDelPrimerBloque(byte[] excel) throws IOException {
        List<String> origenes = layouts.liquidacionDiners().campos().stream()
                .map(CampoDelLayout::origen)
                .toList();
        int tipo = origenes.indexOf("EUN5NU");
        int total = origenes.indexOf("EUT7VL");
        BigDecimal suma = BigDecimal.ZERO;
        try (HSSFWorkbook libro = new HSSFWorkbook(new ByteArrayInputStream(excel))) {
            for (Row fila : libro.getSheetAt(0)) {
                if (fila.getCell(0) == null || fila.getCell(0).getCellType() != CellType.NUMERIC) {
                    continue;
                }
                String registro =
                        NumberToTextConverter.toText(fila.getCell(tipo).getNumericCellValue());
                BigDecimal importe = new BigDecimal(
                        NumberToTextConverter.toText(fila.getCell(total).getNumericCellValue()));
                if (TIPO_DETALLE.equals(registro)) {
                    suma = suma.add(importe);
                } else if (TIPO_TOTAL.equals(registro)) {
                    return importe.subtract(suma);
                }
            }
        }
        throw new IllegalStateException("El archivo no tiene ningún total de bloque");
    }

    private static Map<String, byte[]> miembros(Path zip) throws IOException {
        return miembrosDe(Files.readAllBytes(zip));
    }

    private static Map<String, byte[]> miembrosDe(byte[] zip) {
        Map<String, byte[]> miembros = new LinkedHashMap<>();
        try (ZipInputStream lector = new ZipInputStream(new ByteArrayInputStream(zip))) {
            ZipEntry miembro;
            while ((miembro = lector.getNextEntry()) != null) {
                miembros.put(miembro.getName(), lector.readAllBytes());
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return miembros;
    }
}
