package com.veris.conciliacion.api.sinteticos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.veris.conciliacion.api.integracion.ConfiguracionDePrueba;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.NumberToTextConverter;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** El generador de sintéticos de Diners (TSK-040): sus archivos siguen al layout y a la estructura de los reales. */
@DisplayName("Generador de datos sintéticos de Diners (TSK-040)")
class GeneradorDeSinteticosTest {

    private static final Path CONFIG = Path.of(ConfiguracionDePrueba.RUTA_PACKS);
    private static final LocalDate CORTE = LocalDate.of(2026, 11, 24);
    private static final long SEMILLA = 7L;
    private static final int COLUMNAS_DINERS = 32;

    @TempDir
    private Path salida;

    private GeneradorDeSinteticos.Resultado resultado;
    private LayoutsDelRepositorio layouts;

    @BeforeEach
    void generar() {
        resultado = GeneradorDeSinteticos.generar(CONFIG, salida, CORTE, SEMILLA);
        layouts = LayoutsDelRepositorio.leer(CONFIG);
    }

    @Test
    @DisplayName(
            "TSK-040 La entrega es un ZIP con los tres Excel 97-2003, cada uno con una hoja y la cabecera del layout")
    void entregaConLosTresExcel() throws IOException {
        Map<String, byte[]> miembros = miembros(resultado.entrega());

        assertThat(miembros.keySet()).containsExactly("LIQUIDADOS_DC.XLS", "LIQUIDADOS_ID.XLS", "LIQUIDADOS_IDMC.XLS");
        List<String> columnasDelLayout = layouts.liquidacionDiners().campos().stream()
                .map(campo -> campo.origen())
                .toList();
        assertThat(columnasDelLayout).hasSize(COLUMNAS_DINERS);
        for (Map.Entry<String, byte[]> miembro : miembros.entrySet()) {
            try (HSSFWorkbook libro = new HSSFWorkbook(new ByteArrayInputStream(miembro.getValue()))) {
                assertThat(libro.getNumberOfSheets()).as(miembro.getKey()).isOne();
                assertThat(libro.getSummaryInformation().getTitle()).contains("pendiente-validar-con-real");
                assertThat(textos(libro.getSheetAt(0).getRow(0)))
                        .as(miembro.getKey())
                        .isEqualTo(columnasDelLayout);
            }
        }
    }

    @Test
    @DisplayName("TSK-040 Las llaves, la fecha y los importes van en celdas numéricas, como en los reales (AP-187)")
    void tiposDeCelda() throws IOException {
        Sheet hoja = hoja("LIQUIDADOS_IDMC.XLS");
        Row detalle = hoja.getRow(2);

        for (String columna : List.of("EUN5NU", "EUNUVA", "EUOENU", "EUT7VL", "EUEJNR", "EUNREC", "EUJ6NB")) {
            assertThat(detalle.getCell(indice(columna)).getCellType())
                    .as(columna)
                    .isEqualTo(CellType.NUMERIC);
        }
        for (String columna : List.of("EUPHXT", "EUCOMR", "EUFKXT", "EUAA20")) {
            assertThat(detalle.getCell(indice(columna)).getCellType())
                    .as(columna)
                    .isEqualTo(CellType.STRING);
        }
        assertThat(numero(detalle, "EUN5NU")).isEqualTo("2");
        assertThat(textoDe(detalle, "EUPHXT")).startsWith("999999").hasSize(16);
    }

    @Test
    @DisplayName("AP-285 En la cabecera y el total de cada bloque, EUOENU es la fecha de pago, después del corte; en el"
            + " detalle, la fecha del vale")
    void fechaDePagoEnLosRegistrosDeBloque() throws IOException {
        String pago = GeneradorDeSinteticos.fechaDePago(CORTE).format(DateTimeFormatter.BASIC_ISO_DATE);
        assertThat(GeneradorDeSinteticos.fechaDePago(CORTE)).isAfter(CORTE);

        for (String archivo : List.of("LIQUIDADOS_DC.XLS", "LIQUIDADOS_ID.XLS", "LIQUIDADOS_IDMC.XLS")) {
            for (Row fila : filas(hoja(archivo))) {
                if (fila.getCell(indice("EUN5NU")).getCellType() != CellType.NUMERIC) {
                    continue;
                }
                String tipo = numero(fila, "EUN5NU");
                if (tipo.equals("1") || tipo.equals("3")) {
                    assertThat(numero(fila, "EUOENU")).as(archivo).isEqualTo(pago);
                } else {
                    assertThat(numero(fila, "EUOENU")).as(archivo).isNotEqualTo(pago);
                }
            }
        }
    }

    @Test
    @DisplayName(
            "TSK-040 Cada bloque cuadra: el total suma el detalle, y cada vale es comisión más valor a pagar (DIN-14)")
    void bloquesCuadrados() throws IOException {
        for (String archivo : List.of("LIQUIDADOS_DC.XLS", "LIQUIDADOS_ID.XLS", "LIQUIDADOS_IDMC.XLS")) {
            for (Map<String, BigDecimal> diferencia : descuadres(hoja(archivo))) {
                assertThat(diferencia.values()).as(archivo).allMatch(valor -> valor.signum() == 0);
            }
        }
    }

    @Test
    @DisplayName("TSK-040 La variante descuadrada lleva un centavo de más en el total del primer bloque")
    void varianteDescuadrada() throws IOException {
        Sheet hoja = hojaDe(resultado.variante(), "LIQUIDADOS_DC.XLS");

        List<Map<String, BigDecimal>> descuadres = descuadres(hoja);

        assertThat(descuadres.getFirst().get("EUT7VL")).isEqualByComparingTo("0.01");
        assertThat(descuadres.getFirst().get("EUT8VL")).isEqualByComparingTo("0");
        assertThat(descuadres.get(1).values()).allMatch(valor -> valor.signum() == 0);
    }

    @Test
    @DisplayName("TSK-040 El de Visa repite la fila de cabecera entre sus bloques (DIN-10)")
    void cabeceraRepetida() throws IOException {
        Sheet hoja = hoja("LIQUIDADOS_ID.XLS");

        long repetidas = filas(hoja).stream()
                .skip(1)
                .filter(fila -> fila.getCell(0).getCellType() == CellType.STRING)
                .filter(fila -> "EUN5NU".equals(fila.getCell(0).getStringCellValue()))
                .count();

        assertThat(repetidas).isOne();
    }

    @Test
    @DisplayName("TSK-040 La semana es de miércoles a martes y el vale más reciente es del día del corte")
    void semanaDelCorte() {
        EscenarioDiners escenario = EscenarioDiners.crear(CORTE, SEMILLA);

        assertThat(escenario.vales())
                .extracting(ValeSintetico::fechaVale)
                .allMatch(fecha -> !fecha.isBefore(CORTE.minusDays(6)) && !fecha.isAfter(CORTE))
                .contains(CORTE);
        assertThatThrownBy(() -> EscenarioDiners.crear(CORTE.plusDays(1), SEMILLA))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("martes");
    }

    @Test
    @DisplayName("TSK-040 Sin datos personales: el posible nombre del titular va vacío en todas las filas")
    void sinDatosPersonales() throws IOException {
        for (String archivo : List.of("LIQUIDADOS_DC.XLS", "LIQUIDADOS_ID.XLS", "LIQUIDADOS_IDMC.XLS")) {
            Sheet hoja = hoja(archivo);
            assertThat(filas(hoja).stream()
                            .filter(fila -> fila.getCell(0).getCellType() == CellType.NUMERIC)
                            .map(fila -> textoDe(fila, "EUFKXT")))
                    .as(archivo)
                    .allMatch(String::isEmpty);
        }
    }

    @Test
    @DisplayName(
            "TSK-040 El reporte de BC usa las columnas del layout común, con las 25 cabeceras del reporte de AX (AP-260)")
    void reporteDeBc() throws IOException {
        try (InputStream contenido = Files.newInputStream(resultado.reporteBc());
                XSSFWorkbook libro = new XSSFWorkbook(contenido)) {
            Sheet hoja = libro.getSheetAt(0);

            assertThat(textos(hoja.getRow(0)))
                    .containsExactly(
                            "Num. Lote",
                            "Num. Voucher",
                            "asiento",
                            "Perfil de asiento contable",
                            "Moneda del importe",
                            "Fecha de vencimiento",
                            "Departamento",
                            "Texto de la transacción",
                            "Importe para liquidar",
                            "Texto de la transacción2",
                            "Forma de pago",
                            "Cuenta",
                            "Aprobado por",
                            "Fecha",
                            "Marcar",
                            "Nro. factura",
                            "Cuentas de la empresa",
                            "Fecha límite",
                            "Documento modificado",
                            "Utilizar el descuento por pronto pago",
                            "Moneda",
                            "Tipo de cambio cruzado",
                            "Num. Autorización",
                            "Marca Tarjeta",
                            "Num. Autorización3");
            EscenarioDiners escenario = EscenarioDiners.crear(CORTE, SEMILLA);
            assertThat(hoja.getLastRowNum()).isEqualTo(escenario.partidas().size());
            assertThat(filas(hoja).stream().skip(1).map(fila -> fila.getCell(3).getStringCellValue()))
                    .contains(EscenarioDiners.PERFIL_EXCLUIDO, EscenarioDiners.PERFIL_OTRO_BANCO);
        }
    }

    @Test
    @DisplayName("TSK-040 Los casos: sin registro, colisión, centavos y ceros a la izquierda en BC")
    void casos() {
        EscenarioDiners escenario = EscenarioDiners.crear(CORTE, SEMILLA);

        for (ValeSintetico vale : escenario.vales()) {
            List<PartidaBcSintetica> suyas = escenario.partidas().stream()
                    .filter(p -> p.autorizacion().equals(vale.autorizacion()))
                    .toList();
            switch (vale.caso()) {
                case SIN_REGISTRO -> assertThat(suyas).isEmpty();
                case COLISION -> assertThat(suyas).hasSize(2);
                case DIF_VALOR_CENTAVOS ->
                    assertThat(suyas.getFirst().importe().subtract(vale.total()))
                            .isEqualByComparingTo("0.01");
                case CEROS_A_LA_IZQUIERDA -> {
                    assertThat(suyas.getFirst().voucher()).isEqualTo("00" + vale.voucher());
                    assertThat(suyas.getFirst().lote()).isEqualTo("00" + vale.lote());
                }
                default -> {
                    assertThat(suyas).singleElement().satisfies(p -> {
                        assertThat(p.voucher()).isEqualTo(vale.voucher());
                        assertThat(p.importe()).isEqualByComparingTo(vale.total());
                    });
                }
            }
        }
    }

    @Test
    @DisplayName(
            "TSK-040 Con los mismos argumentos salen los mismos bytes, y lo que ya está igual no se reescribe (SH-02)")
    void reproducibleEIdempotente(@TempDir Path otraSalida) throws IOException {
        GeneradorDeSinteticos.Resultado otro = GeneradorDeSinteticos.generar(CONFIG, otraSalida, CORTE, SEMILLA);
        FileTime antes = Files.getLastModifiedTime(resultado.entrega());

        GeneradorDeSinteticos.generar(CONFIG, salida, CORTE, SEMILLA);

        assertThat(Files.readAllBytes(otro.entrega())).isEqualTo(Files.readAllBytes(resultado.entrega()));
        assertThat(Files.readAllBytes(otro.variante())).isEqualTo(Files.readAllBytes(resultado.variante()));
        assertThat(Files.readAllBytes(otro.reporteBc())).isEqualTo(Files.readAllBytes(resultado.reporteBc()));
        assertThat(Files.readAllBytes(otro.estadoDeCuenta())).isEqualTo(Files.readAllBytes(resultado.estadoDeCuenta()));
        assertThat(Files.readAllBytes(otro.casos())).isEqualTo(Files.readAllBytes(resultado.casos()));
        assertThat(Files.getLastModifiedTime(resultado.entrega())).isEqualTo(antes);
    }

    @Test
    @DisplayName("TSK-040 El manifiesto lista cada vale con su caso y lo marca pendiente de validar con real")
    void manifiesto() throws IOException {
        String casos = Files.readString(resultado.casos());

        assertThat(casos).contains("pendiente-validar-con-real");
        for (CasoSintetico caso : CasoSintetico.values()) {
            assertThat(casos).as(caso.name()).contains("| " + caso.name() + " |");
        }
    }

    /** Por bloque, lo que el total tiene de más sobre la suma del detalle, en las tres columnas de importe. */
    private List<Map<String, BigDecimal>> descuadres(Sheet hoja) {
        List<Map<String, BigDecimal>> descuadres = new ArrayList<>();
        Map<String, BigDecimal> suma = null;
        for (Row fila : filas(hoja).subList(1, filas(hoja).size())) {
            if (fila.getCell(0).getCellType() != CellType.NUMERIC) {
                continue;
            }
            switch (numero(fila, "EUN5NU")) {
                case "1" ->
                    suma = new LinkedHashMap<>(
                            Map.of("EUT7VL", BigDecimal.ZERO, "EUT8VL", BigDecimal.ZERO, "EUT9VL", BigDecimal.ZERO));
                case "2" -> {
                    if (!"0".equals(numero(fila, "EUUCVL"))) {
                        // Un rechazado está en el detalle, sin nada que pagar, y el total no lo suma (AP-409)
                        assertThat(importe(fila, "EUT9VL")).isZero();
                        continue;
                    }
                    assertThat(importe(fila, "EUT7VL"))
                            .isEqualByComparingTo(importe(fila, "EUT8VL").add(importe(fila, "EUT9VL")));
                    for (String columna : suma.keySet()) {
                        suma.merge(columna, importe(fila, columna), BigDecimal::add);
                    }
                }
                case "3" -> {
                    Map<String, BigDecimal> diferencia = new LinkedHashMap<>();
                    for (Map.Entry<String, BigDecimal> columna : suma.entrySet()) {
                        diferencia.put(
                                columna.getKey(),
                                importe(fila, columna.getKey()).subtract(columna.getValue()));
                    }
                    descuadres.add(diferencia);
                }
                default -> throw new IllegalStateException("Tipo de registro inesperado");
            }
        }
        return descuadres;
    }

    private Sheet hoja(String archivo) throws IOException {
        return hojaDe(resultado.entrega(), archivo);
    }

    private static Sheet hojaDe(Path zip, String archivo) throws IOException {
        try (HSSFWorkbook libro =
                new HSSFWorkbook(new ByteArrayInputStream(miembros(zip).get(archivo)))) {
            return libro.getSheetAt(0);
        }
    }

    private static Map<String, byte[]> miembros(Path zip) throws IOException {
        Map<String, byte[]> miembros = new LinkedHashMap<>();
        try (ZipInputStream lector = new ZipInputStream(Files.newInputStream(zip))) {
            ZipEntry miembro;
            while ((miembro = lector.getNextEntry()) != null) {
                miembros.put(miembro.getName(), lector.readAllBytes());
            }
        }
        return miembros;
    }

    private static List<Row> filas(Sheet hoja) {
        List<Row> filas = new ArrayList<>();
        hoja.forEach(filas::add);
        return filas;
    }

    private static List<String> textos(Row fila) {
        List<String> textos = new ArrayList<>();
        fila.forEach(celda -> textos.add(celda.getStringCellValue()));
        return textos;
    }

    private int indice(String columna) {
        return layouts.liquidacionDiners().campos().stream()
                .map(campo -> campo.origen())
                .toList()
                .indexOf(columna);
    }

    private String numero(Row fila, String columna) {
        return NumberToTextConverter.toText(fila.getCell(indice(columna)).getNumericCellValue());
    }

    private BigDecimal importe(Row fila, String columna) {
        return new BigDecimal(numero(fila, columna));
    }

    @Test
    @DisplayName("TSK-040 El estado de cuenta de la semana sale con las ocho columnas del layout y el manifiesto dice"
            + " qué se espera de cada liquidación al cruzarlo (AP-233)")
    void estadoDeCuenta() throws IOException {
        try (InputStream contenido = Files.newInputStream(resultado.estadoDeCuenta());
                XSSFWorkbook libro = new XSSFWorkbook(contenido)) {
            Row cabecera = libro.getSheetAt(0).getRow(0);
            List<String> nombres = new ArrayList<>();
            cabecera.forEach(celda -> nombres.add(celda.getStringCellValue()));
            assertThat(nombres)
                    .containsExactly("Fecha", "Codigo", "Concepto", "Tipo", "Documento", "Oficina", "Monto", "Saldo");
        }
        assertThat(Files.readString(resultado.casos()))
                .contains("## Estado de cuenta del banco receptor")
                .contains("Colisión")
                .contains("Propuesta en amarillo: se acepta con su justificación");
    }

    private String textoDe(Row fila, String columna) {
        Cell celda = fila.getCell(indice(columna));
        return celda.getStringCellValue();
    }
}
