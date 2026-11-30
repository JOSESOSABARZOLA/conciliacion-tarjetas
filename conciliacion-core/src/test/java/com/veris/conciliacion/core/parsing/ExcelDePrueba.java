package com.veris.conciliacion.core.parsing;

import com.veris.conciliacion.core.canonical.CamposCanonicos;
import com.veris.conciliacion.core.pack.AmbitoPack;
import com.veris.conciliacion.core.pack.BankPack;
import com.veris.conciliacion.core.pack.BankPackLoader;
import com.veris.conciliacion.core.pack.ContenidoPack;
import com.veris.conciliacion.core.pack.EsquemasPack;
import com.veris.conciliacion.core.pack.LayoutDelPack;
import com.veris.conciliacion.core.pack.PackLoadReport;
import com.veris.conciliacion.core.pack.RolLayout;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

/**
 * Excel sintéticos para las pruebas del parser, escritos aquí con POI, y los packs reales de {@code config/}. Los
 * datos son inventados (pendiente de validar con real); el layout es el del pack, que es lo que se prueba.
 */
final class ExcelDePrueba {

    static final Path CONFIG = Path.of("..", "config");

    /** Una fórmula: el texto que va en la celda como fórmula de Excel. */
    record Formula(String texto) {}

    private static PackLoadReport reporte;

    private ExcelDePrueba() {}

    /** Todos los packs de {@code config/}, sin nombrar ningún banco (R-03). */
    static synchronized PackLoadReport packs() {
        if (reporte == null) {
            ContenidoPack comun = leer(AmbitoPack.COMUN, BankPackLoader.CARPETA_COMUN, CONFIG.resolve("common"));
            List<ContenidoPack> liquidadores = new ArrayList<>();
            try (Stream<Path> carpetas = Files.list(CONFIG.resolve("banks"))) {
                carpetas.filter(carpeta -> Files.isRegularFile(carpeta.resolve("bank.yaml")))
                        .sorted()
                        .forEach(carpeta -> liquidadores.add(leer(
                                AmbitoPack.LIQUIDADOR, carpeta.getFileName().toString(), carpeta)));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            reporte = new BankPackLoader(esquemas()).cargar(comun, liquidadores, "prueba");
        }
        return reporte;
    }

    /** El primer pack con un layout de liquidación en Excel 97-2003 con cuadre por bloque. */
    static BankPack packDelLiquidador() {
        return packs().habilitados().values().stream()
                .filter(pack -> pack.layouts().stream().anyMatch(ExcelDePrueba::esExcelConCuadre))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Ningún pack tiene un layout xls con cuadre por bloque"));
    }

    static LayoutDelPack layoutDeLiquidacion() {
        return packDelLiquidador().layouts().stream()
                .filter(ExcelDePrueba::esExcelConCuadre)
                .findFirst()
                .orElseThrow();
    }

    /** El layout del reporte de cuentas por cobrar abiertas del pack común. */
    static LayoutDelPack layoutDelReporte() {
        return packs().comun().orElseThrow().layouts().stream()
                .filter(layout -> layout.rol() == RolLayout.PARTIDAS_ABIERTAS)
                .findFirst()
                .orElseThrow();
    }

    /** La cabecera del layout: las columnas que se leen, en orden, con su nombre provisional si lo tienen. */
    static List<Object> cabecera(LayoutDelPack layout) {
        return new ArrayList<>(layout.campos().stream()
                .flatMap(campo -> campo.columna().stream())
                .toList());
    }

    /** Una fila con estos valores por campo canónico, en las columnas del layout; lo demás, vacío. */
    static List<Object> fila(LayoutDelPack layout, Map<String, Object> porDestino) {
        List<Object> fila = new ArrayList<>();
        for (LayoutDelPack.CampoDelLayout campo : layout.campos()) {
            if (campo.columna().isPresent()) {
                fila.add(porDestino.getOrDefault(campo.destino(), ""));
            }
        }
        return fila;
    }

    private static boolean esExcelConCuadre(LayoutDelPack layout) {
        return layout.rol() == RolLayout.LIQUIDACION_ADQUIRENTE
                && "xls".equals(layout.archivo().formato())
                && layout.cuadre().isPresent();
    }

    static CamposCanonicos campos() {
        return packs().comun().orElseThrow().camposCanonicos().orElseThrow();
    }

    /** Un libro con una hoja y estas filas: texto, número ({@link BigDecimal} o entero) o {@link Formula}. */
    static byte[] libro(List<List<Object>> filas) {
        try (HSSFWorkbook libro = new HSSFWorkbook();
                ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            Sheet hoja = libro.createSheet("PRUEBASINTETICA");
            for (List<Object> valores : filas) {
                Row fila = hoja.createRow(hoja.getPhysicalNumberOfRows());
                for (int i = 0; i < valores.size(); i++) {
                    escribir(fila.createCell(i), valores.get(i));
                }
            }
            libro.write(salida);
            return salida.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void escribir(Cell celda, Object valor) {
        switch (valor) {
            // Excel guarda los números en coma flotante; la prueba escribe como los reales y el lector lee texto
            case BigDecimal numero -> celda.setCellValue(numero.doubleValue());
            case Integer entero -> celda.setCellValue(entero);
            case Formula formula -> celda.setCellFormula(formula.texto());
            default -> celda.setCellValue(valor.toString());
        }
    }

    private static EsquemasPack esquemas() {
        Map<String, String> esquemas = new HashMap<>();
        for (String nombre : EsquemasPack.nombresRequeridos()) {
            esquemas.put(nombre, texto(CONFIG.resolve("schema").resolve(nombre)));
        }
        return new EsquemasPack(esquemas);
    }

    private static ContenidoPack leer(AmbitoPack ambito, String carpeta, Path directorio) {
        Map<String, String> archivos = new TreeMap<>();
        try (Stream<Path> rutas = Files.walk(directorio)) {
            rutas.filter(Files::isRegularFile)
                    .map(directorio::relativize)
                    .filter(ruta -> ruta.toString().endsWith(".yaml"))
                    .filter(ruta -> !ruta.startsWith("samples") && !ruta.startsWith("golden"))
                    .forEach(ruta -> archivos.put(ruta.toString().replace('\\', '/'), texto(directorio.resolve(ruta))));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return ContenidoPack.de(ambito, carpeta, archivos);
    }

    private static String texto(Path archivo) {
        try {
            return Files.readString(archivo, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
