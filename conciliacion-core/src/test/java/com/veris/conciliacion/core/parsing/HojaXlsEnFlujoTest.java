package com.veris.conciliacion.core.parsing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.veris.conciliacion.core.pack.LayoutDelPack.ArchivoDelLayout;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import org.apache.poi.hssf.record.BOFRecord;
import org.apache.poi.hssf.record.BoundSheetRecord;
import org.apache.poi.hssf.record.EOFRecord;
import org.apache.poi.hssf.record.ExtendedFormatRecord;
import org.apache.poi.hssf.record.LabelSSTRecord;
import org.apache.poi.hssf.record.MulBlankRecord;
import org.apache.poi.hssf.record.MulRKRecord;
import org.apache.poi.hssf.record.RKRecord;
import org.apache.poi.hssf.record.Record;
import org.apache.poi.hssf.record.RecordInputStream;
import org.apache.poi.hssf.record.RowRecord;
import org.apache.poi.hssf.record.SSTRecord;
import org.apache.poi.hssf.record.common.UnicodeString;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FormulaError;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** La lectura en flujo de un Excel 97-2003 da lo mismo que cargarlo entero (AP-389). */
@DisplayName("Lector de Excel 97-2003 en flujo (AP-389)")
class HojaXlsEnFlujoTest {

    private static final int FILAS_MAXIMAS = 65_536;

    /** La segunda hoja, con dos filas de título por encima de la cabecera. */
    private static final ArchivoDelLayout CON_TITULO =
            new ArchivoDelLayout("xls", Optional.empty(), Optional.of(1), 4, true, List.of());

    /** La segunda hoja, sin cabecera, desde la segunda fila. */
    private static final ArchivoDelLayout SIN_CABECERA =
            new ArchivoDelLayout("xls", Optional.empty(), Optional.of(1), 2, false, List.of());

    private static final ArchivoDelLayout UNA_HOJA =
            new ArchivoDelLayout("xls", Optional.empty(), Optional.empty(), 2, true, List.of());

    @Test
    @DisplayName("CP-015-03-9 Leído en flujo, un .xls da lo mismo que cargado entero: textos, números, fechas, huecos y"
            + " filas vacías, en la hoja del layout y sin mirar lo que hay por encima de la cabecera")
    void igualQueCargadoEntero() {
        byte[] libro = libroVariado(hoja -> {});

        assertThat(leer(libro, CON_TITULO)).isEqualTo(LibroXlsEnMemoria.leer(libro, CON_TITULO));
        assertThat(leer(libro, SIN_CABECERA)).isEqualTo(LibroXlsEnMemoria.leer(libro, SIN_CABECERA));
        assertThat(leer(libro, CON_TITULO).filas()).hasSizeGreaterThan(300);
    }

    @Test
    @DisplayName(
            "CP-015-03-9 Una fórmula o una celda con error en las filas de datos rechazan el .xls con el mismo motivo"
                    + " que al cargarlo entero")
    void mismosRechazos() {
        byte[] conFormula = libroVariado(hoja -> hoja.getRow(200).createCell(3).setCellFormula("B4*2"));
        byte[] conError =
                libroVariado(hoja -> hoja.getRow(150).createCell(12).setCellErrorValue(FormulaError.DIV0.getCode()));

        for (byte[] libro : List.of(conFormula, conError)) {
            String motivo = mensaje(() -> LibroXlsEnMemoria.leer(libro, CON_TITULO));
            assertThatThrownBy(() -> leer(libro, CON_TITULO))
                    .isInstanceOf(LecturaNoValida.class)
                    .hasMessage(motivo);
        }
    }

    @Test
    @DisplayName("AP-541 Con varias fórmulas y celdas con error, el .xls también las dice todas, y cuenta las que pasan"
            + " de las 500 que guarda")
    void variasCeldasNoAdmitidas() {
        byte[] libro = libroVariado(hoja -> {
            hoja.getRow(150).createCell(12).setCellErrorValue(FormulaError.DIV0.getCode());
            for (int columna = 20; columna < 220; columna++) {
                hoja.getRow(200).createCell(columna).setCellFormula("1+1");
                hoja.getRow(201).createCell(columna).setCellFormula("1+1");
                hoja.getRow(202).createCell(columna).setCellFormula("1+1");
            }
        });

        assertThatThrownBy(() -> leer(libro, CON_TITULO)).isInstanceOfSatisfying(LecturaNoValida.class, motivo -> {
            assertThat(motivo).hasMessageStartingWith("Hay 601 celdas");
            assertThat(motivo.filas())
                    .extracting(ResultadoNormalizacion.Anotacion::linea)
                    .containsExactly(151, 201, 202, 203);
        });
    }

    @Test
    @DisplayName("CP-015-03-10 Los registros que escribe Excel y no POI se leen: números compactos (RK), varios números"
            + " seguidos (MulRK) y varias celdas vacías seguidas (MulBlank)")
    void registrosQueEscribeExcel() {
        SSTRecord textos = new SSTRecord();
        HojaXlsEnFlujo hoja = new HojaXlsEnFlujo(UNA_HOJA, FILAS_MAXIMAS, cabecera -> {});
        BOFRecord inicioDelLibro = new BOFRecord();
        inicioDelLibro.setType(BOFRecord.TYPE_WORKBOOK);
        ExtendedFormatRecord general = new ExtendedFormatRecord();
        ExtendedFormatRecord fecha = new ExtendedFormatRecord();
        fecha.setFormatIndex((short) 14);

        List<Record> registros = List.of(
                inicioDelLibro,
                general,
                fecha,
                new BoundSheetRecord("PRUEBASINTETICA"),
                textos,
                EOFRecord.instance,
                BOFRecord.createSheetBOF(),
                new RowRecord(0),
                new RowRecord(1),
                texto(textos, 0, 0, "VOUCHER"),
                texto(textos, 0, 1, "VALOR"),
                texto(textos, 0, 2, "FECHA"),
                // 4521 entero, 12,50 como entero por 100 y el 3 de noviembre de 2026 con el estilo de fecha
                varios(1, 0, new int[] {0, 0, 1}, new int[] {rkEntero(4521), rkEntero(1250) | 1, rkEntero(46_329)}),
                uno(2, 0, 0, rkEntero(8)),
                new MulBlankRecord(2, 1, new short[] {0, 0}),
                new MulBlankRecord(3, 0, new short[] {0, 0, 0}),
                EOFRecord.instance);
        registros.forEach(hoja::processRecord);

        HojaLeida leida = hoja.leida();
        assertThat(leida.cabecera()).containsExactly("VOUCHER", "VALOR", "FECHA");
        assertThat(leida.filas())
                .containsExactly(
                        new HojaLeida.Fila(2, List.of("4521", "12.5", "2026-11-03")),
                        new HojaLeida.Fila(3, List.of("8", "", "")));
    }

    private static HojaLeida leer(byte[] libro, ArchivoDelLayout archivo) {
        return LectorXls.leer(new ByteArrayInputStream(libro), archivo, FILAS_MAXIMAS);
    }

    private static String mensaje(Runnable lectura) {
        try {
            lectura.run();
        } catch (LecturaNoValida e) {
            return e.getMessage();
        }
        throw new AssertionError("Cargado entero, el libro debía rechazarse");
    }

    /**
     * Un libro con dos hojas. La primera tiene una fórmula y una celda con error, que no se leen. La segunda tiene un
     * título con una fórmula, la cabecera en la tercera fila y 400 filas de datos con lo que puede traer un reporte.
     */
    private static byte[] libroVariado(Consumer<Sheet> retocar) {
        try (HSSFWorkbook libro = new HSSFWorkbook();
                ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            Sheet otra = libro.createSheet("OTRA");
            otra.createRow(0).createCell(0).setCellFormula("1+1");
            otra.createRow(1).createCell(0).setCellErrorValue(FormulaError.NA.getCode());

            CellStyle fechaIntegrada = estilo(libro, (short) 14);
            CellStyle fechaPropia = estilo(libro, libro.createDataFormat().getFormat("dd/mm/yyyy"));
            CellStyle fechaYHora = estilo(libro, libro.createDataFormat().getFormat("yyyy-mm-dd hh:mm:ss"));
            CellStyle miles = estilo(libro, libro.createDataFormat().getFormat("#,##0.00"));

            Sheet hoja = libro.createSheet("PRUEBASINTETICA");
            hoja.createRow(0).createCell(0).setCellFormula("2+2");
            hoja.createRow(1).createCell(0).setCellValue("Título del reporte");
            Row cabecera = hoja.createRow(2);
            String[] nombres = {"VALE", "VALOR", "FECHA", "", "NOTA", "ACTIVO"};
            for (int i = 0; i < nombres.length; i++) {
                if (!nombres[i].isEmpty()) {
                    cabecera.createCell(i).setCellValue(nombres[i]);
                }
            }
            for (int i = 0; i < 400; i++) {
                Row fila = hoja.createRow(3 + i);
                if (i % 50 == 49) {
                    continue;
                }
                if (i % 41 == 40) {
                    fila.createCell(2).setCellStyle(miles);
                    fila.createCell(3).setCellStyle(miles);
                    continue;
                }
                fila.createCell(0).setCellValue("VALE-" + i + (i % 3 == 0 ? " Ñandú café" : ""));
                numero(fila.createCell(1), i);
                fecha(fila.createCell(2), i, fechaIntegrada, fechaPropia, fechaYHora, miles);
                if (i % 7 == 0) {
                    fila.createCell(3).setCellStyle(miles);
                    fila.createCell(4).setCellStyle(miles);
                } else {
                    fila.createCell(4).setCellValue(i % 11 == 0 ? "X".repeat(9_000) : "nota " + i);
                }
                fila.createCell(5).setCellValue(i % 2 == 0);
                if (i % 13 == 0) {
                    fila.createCell(12).setCellValue(i);
                }
            }
            retocar.accept(hoja);
            libro.write(salida);
            return salida.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static CellStyle estilo(HSSFWorkbook libro, short formato) {
        CellStyle estilo = libro.createCellStyle();
        estilo.setDataFormat(formato);
        return estilo;
    }

    /** Enteros, decimales, negativos, muy grandes y muy pequeños, como los guarda Excel: en coma flotante. */
    private static BigDecimal numeroDecimal(int i) {
        return switch (i % 5) {
            case 0 -> BigDecimal.valueOf(i * 37L);
            case 1 -> BigDecimal.valueOf(i).movePointLeft(2);
            case 2 -> new BigDecimal("-0.07").subtract(BigDecimal.valueOf(i));
            case 3 -> new BigDecimal("123456789012.34");
            default -> new BigDecimal("0.000001");
        };
    }

    private static void numero(Cell celda, int i) {
        celda.setCellValue(numeroDecimal(i).doubleValue());
    }

    private static void fecha(
            Cell celda, int i, CellStyle integrada, CellStyle propia, CellStyle conHora, CellStyle miles) {
        switch (i % 4) {
            case 0 -> {
                celda.setCellValue(LocalDate.of(2026, 1, 1).plusDays(i));
                celda.setCellStyle(integrada);
            }
            case 1 -> {
                celda.setCellValue(LocalDate.of(2026, 1, 1).plusDays(i));
                celda.setCellStyle(propia);
            }
            case 2 -> {
                celda.setCellValue(LocalDateTime.of(2026, 11, 3, 10, 15, 30).plusHours(i));
                celda.setCellStyle(conHora);
            }
            default -> {
                // Una fecha con un formato de número: se lee como número
                numero(celda, i);
                celda.setCellStyle(miles);
            }
        }
    }

    private static LabelSSTRecord texto(SSTRecord textos, int fila, int columna, String valor) {
        LabelSSTRecord celda = new LabelSSTRecord();
        celda.setRow(fila);
        celda.setColumn((short) columna);
        celda.setSSTIndex(textos.addString(new UnicodeString(valor)));
        return celda;
    }

    /** Un número entero en el formato compacto de Excel (RK): el valor desplazado dos bits, con la marca de entero. */
    private static int rkEntero(int valor) {
        return (valor << 2) | 2;
    }

    private static RKRecord uno(int fila, int columna, int estilo, int rk) {
        ByteBuffer cuerpo = ByteBuffer.allocate(10).order(ByteOrder.LITTLE_ENDIAN);
        cuerpo.putShort((short) fila)
                .putShort((short) columna)
                .putShort((short) estilo)
                .putInt(rk);
        return new RKRecord(flujo(RKRecord.sid, cuerpo.array()));
    }

    private static MulRKRecord varios(int fila, int primera, int[] estilos, int[] rks) {
        ByteBuffer cuerpo = ByteBuffer.allocate(6 + 6 * rks.length).order(ByteOrder.LITTLE_ENDIAN);
        cuerpo.putShort((short) fila).putShort((short) primera);
        for (int i = 0; i < rks.length; i++) {
            cuerpo.putShort((short) estilos[i]).putInt(rks[i]);
        }
        cuerpo.putShort((short) (primera + rks.length - 1));
        return new MulRKRecord(flujo(MulRKRecord.sid, cuerpo.array()));
    }

    private static RecordInputStream flujo(short sid, byte[] cuerpo) {
        ByteBuffer registro = ByteBuffer.allocate(4 + cuerpo.length).order(ByteOrder.LITTLE_ENDIAN);
        registro.putShort(sid).putShort((short) cuerpo.length).put(cuerpo);
        RecordInputStream flujo = new RecordInputStream(new ByteArrayInputStream(registro.array()));
        flujo.nextRecord();
        return flujo;
    }
}
