package com.veris.conciliacion.core.exporterp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.veris.conciliacion.core.canonical.Money;
import com.veris.conciliacion.core.expresiones.Valor;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * El archivo al ERP con el formato del pack (HU-043; DIN-21; VF-37): barra vertical, punto decimal, fecha DD/MM/AAAA,
 * sin campos vacíos y en orden fijo. Valores inventados.
 */
@DisplayName("Archivo al ERP (HU-043; DIN-21, VF-37)")
class ArchivoContableTest {

    private static final FormatoCsv FORMATO = new FormatoCsv("|", ".");

    private static final PlantillaContable PLANTILLA = new PlantillaContable(
            "cxc",
            "cxc",
            List.of(
                    columna("Cuenta", "cuenta_liquidador_ruc"),
                    new ColumnaContable("Fecha", Optional.of("fecha_contable"), Optional.of("DD/MM/AAAA")),
                    columna("Valor", "valor_total"),
                    columna("Lote", "lote"),
                    columna("Voucher", "voucher"),
                    columna("Origen", "'SINTETICO'")));

    private static ColumnaContable columna(String nombre, String fuente) {
        return new ColumnaContable(nombre, Optional.of(fuente), Optional.empty());
    }

    private static Map<String, Valor> linea(String valor, String voucher) {
        Map<String, Valor> campos = new HashMap<>();
        campos.put("cuenta_liquidador_ruc", Valor.texto("RUC-SINT-01"));
        campos.put("fecha_contable", Valor.fecha(LocalDate.of(2026, 12, 3)));
        campos.put("valor_total", Valor.numero(new BigDecimal(valor)));
        campos.put("lote", Valor.texto("000777"));
        campos.put("voucher", Valor.texto(voucher));
        return campos;
    }

    @Test
    @DisplayName("CP-043-01-1 Una línea por voucher, en el orden de la plantilla, con los formatos del pack")
    void formato() {
        ArchivoContable.Serializado archivo = ArchivoContable.serializar(
                PLANTILLA, FORMATO, List.of(linea("1250.5", "4521"), linea("10.00", "4522")), "valor_total");

        assertThat(archivo.contenido())
                .isEqualTo("RUC-SINT-01|03/12/2026|1250.50|000777|4521|SINTETICO\n"
                        + "RUC-SINT-01|03/12/2026|10.00|000777|4522|SINTETICO\n");
        assertThat(archivo.totalLineas()).isEqualTo(2);
        assertThat(archivo.totalValor()).isEqualTo(Money.de("1260.50"));
        assertThat(archivo.lineas().getFirst())
                .containsEntry("Valor", "1250.50")
                .containsEntry("Fecha", "03/12/2026");
    }

    @Test
    @DisplayName("CP-043-03-1 Una sola fecha contable en todas las líneas")
    void unaSolaFecha() {
        ArchivoContable.Serializado archivo = ArchivoContable.serializar(
                PLANTILLA, FORMATO, List.of(linea("1.00", "1"), linea("2.00", "2"), linea("3.00", "3")), "valor_total");

        assertThat(archivo.lineas()).extracting(campos -> campos.get("Fecha")).containsOnly("03/12/2026");
    }

    @Test
    @DisplayName("DIN-21 Un campo vacío, sin fuente o con el separador no deja generar el archivo, y dice dónde")
    void camposNoValidos() {
        Map<String, Valor> sinLote = linea("1.00", "1");
        sinLote.put("lote", Valor.Nulo.VALOR);
        Map<String, Valor> conSeparador = linea("2.00", "2|3");
        PlantillaContable sinFuente = new PlantillaContable(
                "cxc", "cxc", List.of(new ColumnaContable("Cuenta", Optional.empty(), Optional.empty())));

        assertThatThrownBy(() ->
                        ArchivoContable.serializar(PLANTILLA, FORMATO, List.of(sinLote, conSeparador), "valor_total"))
                .isInstanceOfSatisfying(
                        ArchivoNoValido.class,
                        error -> assertThat(error.problemas())
                                .containsExactly(
                                        "Línea 1, columna Lote: vacía",
                                        "Línea 2, columna Voucher: lleva el separador"));
        assertThatThrownBy(() -> ArchivoContable.serializar(sinFuente, FORMATO, List.of(linea("1.00", "1")), "x"))
                .isInstanceOf(ArchivoNoValido.class)
                .hasMessageContaining("sin fuente");
    }

    @Test
    @DisplayName("RNF-040 Un importe con más de 2 decimales no se redondea: no se genera")
    void sinRedondeo() {
        assertThatThrownBy(() ->
                        ArchivoContable.serializar(PLANTILLA, FORMATO, List.of(linea("1.005", "1")), "valor_total"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("CP-VF37-1 Releer el archivo da las mismas líneas y el mismo total; si no, no se genera")
    void relectura() {
        ArchivoContable.Serializado archivo = ArchivoContable.serializar(
                PLANTILLA, FORMATO, List.of(linea("1250.50", "4521"), linea("10.00", "4522")), "valor_total");

        ArchivoContable.releer(archivo.contenido(), PLANTILLA, FORMATO, "valor_total", 2, Money.de("1260.50"));

        assertThatThrownBy(() -> ArchivoContable.releer(
                        archivo.contenido(), PLANTILLA, FORMATO, "valor_total", 3, Money.de("1260.50")))
                .isInstanceOf(ArchivoNoValido.class)
                .hasMessageContaining("2 líneas");
        assertThatThrownBy(() -> ArchivoContable.releer(
                        archivo.contenido(), PLANTILLA, FORMATO, "valor_total", 2, Money.de("1260.51")))
                .isInstanceOf(ArchivoNoValido.class)
                .hasMessageContaining("1260.50");
        assertThatThrownBy(
                        () -> ArchivoContable.releer("a|b\n", PLANTILLA, FORMATO, "valor_total", 1, Money.de("1.00")))
                .isInstanceOf(ArchivoNoValido.class)
                .hasMessageContaining("columnas");
    }

    /**
     * La forma del archivo de Diners para el ERP (AP-260, B-04): con cabecera, y columnas que van vacías a propósito,
     * declaradas con la constante vacía. Nombres y valores inventados, salvo la forma.
     */
    private static final FormatoCsv CON_CABECERA = new FormatoCsv("|", ".", true);

    private static final PlantillaContable CON_VACIAS = new PlantillaContable(
            "cxc",
            "cxc",
            List.of(
                    columna("Cuenta", "cuenta_liquidador_ruc"),
                    columna("Factura ", "''"),
                    new ColumnaContable("Fecha", Optional.of("fecha_contable"), Optional.of("DD/MM/AAAA")),
                    columna("Valor", "valor_total"),
                    columna("Retención", "''"),
                    columna("Lote", "lote"),
                    columna("Voucher", "voucher")));

    @Test
    @DisplayName("CP-043-01-3 Con cabecera, la primera línea son los nombres de las columnas tal cual, y no cuenta como"
            + " línea ni en el total; el valor va siempre con dos decimales")
    void conCabecera() {
        ArchivoContable.Serializado archivo = ArchivoContable.serializar(
                CON_VACIAS, CON_CABECERA, List.of(linea("99.9", "4521"), linea("100", "4522")), "valor_total");

        assertThat(archivo.contenido())
                .isEqualTo("Cuenta|Factura |Fecha|Valor|Retención|Lote|Voucher\n"
                        + "RUC-SINT-01||03/12/2026|99.90||000777|4521\n"
                        + "RUC-SINT-01||03/12/2026|100.00||000777|4522\n");
        assertThat(archivo.totalLineas()).isEqualTo(2);
        assertThat(archivo.totalValor()).isEqualTo(Money.de("199.90"));
        assertThat(archivo.lineas()).hasSize(2);
        assertThat(archivo.lineas().getFirst()).containsEntry("Factura ", "").containsEntry("Valor", "99.90");
    }

    @Test
    @DisplayName("CP-043-01-6 Con un decimal como mínimo, el valor va como en el archivo de VERIS: sin el cero del"
            + " segundo decimal, y con el mismo total al releer (AP-491)")
    void conUnDecimalComoMinimo() {
        FormatoCsv formato = new FormatoCsv("|", ".", true, 1);

        ArchivoContable.Serializado archivo = ArchivoContable.serializar(
                CON_VACIAS,
                formato,
                List.of(linea("100.00", "1"), linea("25.50", "2"), linea("25.04", "3"), linea("0.10", "4")),
                "valor_total");

        assertThat(archivo.lineas())
                .extracting(campos -> campos.get("Valor"))
                .containsExactly("100.0", "25.5", "25.04", "0.1");
        assertThat(archivo.totalValor()).isEqualTo(Money.de("150.64"));
        ArchivoContable.releer(archivo.contenido(), CON_VACIAS, formato, "valor_total", 4, Money.de("150.64"));
        assertThatThrownBy(() -> new FormatoCsv("|", ".", true, 0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("CP-043-01-4 Solo va vacía la columna declarada con la constante vacía: cualquier otra vacía sigue"
            + " sin dejar generar el archivo (DIN-21)")
    void soloLasDeclaradasVacias() {
        Map<String, Valor> sinLote = linea("1.00", "1");
        sinLote.put("lote", Valor.Nulo.VALOR);

        assertThatThrownBy(() -> ArchivoContable.serializar(CON_VACIAS, CON_CABECERA, List.of(sinLote), "valor_total"))
                .isInstanceOf(ArchivoNoValido.class)
                .hasMessageContaining("columna Lote: vacía")
                .hasMessageNotContaining("Factura");
    }

    @Test
    @DisplayName("CP-043-01-5 Un nombre de columna con el separador no deja generar un archivo con cabecera")
    void cabeceraConSeparador() {
        PlantillaContable conSeparador = new PlantillaContable(
                "cxc", "cxc", List.of(columna("Cuenta|RUC", "cuenta_liquidador_ruc"), columna("Lote", "lote")));

        assertThatThrownBy(() -> ArchivoContable.serializar(
                        conSeparador, CON_CABECERA, List.of(linea("1.00", "1")), "valor_total"))
                .isInstanceOf(ArchivoNoValido.class)
                .hasMessageContaining("Cabecera");
    }

    @Test
    @DisplayName("CP-VF37-2 Al releer un archivo con cabecera, la cabecera se comprueba y no cuenta como línea")
    void relecturaConCabecera() {
        ArchivoContable.Serializado archivo = ArchivoContable.serializar(
                CON_VACIAS, CON_CABECERA, List.of(linea("1250.50", "4521"), linea("10.00", "4522")), "valor_total");

        ArchivoContable.releer(archivo.contenido(), CON_VACIAS, CON_CABECERA, "valor_total", 2, Money.de("1260.50"));

        String otraCabecera = archivo.contenido().replaceFirst("Factura ", "Factura");
        assertThatThrownBy(() -> ArchivoContable.releer(
                        otraCabecera, CON_VACIAS, CON_CABECERA, "valor_total", 2, Money.de("1260.50")))
                .isInstanceOf(ArchivoNoValido.class)
                .hasMessageContaining("cabecera");
        String sinCabecera = archivo.contenido().substring(archivo.contenido().indexOf('\n') + 1);
        assertThatThrownBy(() -> ArchivoContable.releer(
                        sinCabecera, CON_VACIAS, CON_CABECERA, "valor_total", 2, Money.de("1260.50")))
                .isInstanceOf(ArchivoNoValido.class);
    }
}
