package com.veris.conciliacion.core.pack;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Los layouts de un pack, vistos por la ingesta (HU-015)")
class LayoutDelPackTest {

    private static LayoutDelPack conPatron(String patron) {
        return conPatron(patron, List.of());
    }

    private static LayoutDelPack conPatron(String patron, List<LayoutDelPack.ArchivoDeshabilitado> deshabilitados) {
        return new LayoutDelPack(
                "layouts/prueba.yaml",
                "prueba",
                RolLayout.LIQUIDACION_ADQUIRENTE,
                Optional.ofNullable(patron),
                deshabilitados,
                List.of(),
                new LayoutDelPack.ArchivoDelLayout("xls", Optional.empty(), Optional.empty(), 2, true, List.of()),
                List.of(),
                List.of(),
                Optional.empty());
    }

    @Test
    @DisplayName("CP-015-02-2 El patrón de nombre admite los archivos del ZIP sin distinguir mayúsculas")
    void patronSinDistinguirMayusculas() {
        LayoutDelPack layout = conPatron("LIQUIDADOS_*.XLS");

        assertThat(layout.admiteNombre("LIQUIDADOS_A.XLS")).isTrue();
        assertThat(layout.admiteNombre("liquidados_b.xls")).isTrue();
        assertThat(layout.admiteNombre("LIQUIDADOS_A.TXT")).isFalse();
        assertThat(layout.admiteNombre("OTRO_LIQUIDADOS_A.XLS")).isFalse();
    }

    @Test
    @DisplayName(
            "CP-015-02-9 Un archivo deshabilitado en el layout da su motivo, sin distinguir mayúsculas; los demás no")
    void archivoDeshabilitado() {
        LayoutDelPack layout = conPatron(
                "LIQUIDADOS_*.XLS",
                List.of(new LayoutDelPack.ArchivoDeshabilitado("LIQUIDADOS_B.XLS", "Ya viene en otro archivo")));

        assertThat(layout.motivoDeshabilitado("LIQUIDADOS_B.XLS")).contains("Ya viene en otro archivo");
        assertThat(layout.motivoDeshabilitado("liquidados_b.xls")).contains("Ya viene en otro archivo");
        assertThat(layout.motivoDeshabilitado("LIQUIDADOS_A.XLS")).isEmpty();
        assertThat(layout.motivoDeshabilitado("LIQUIDADOS_B.TXT")).isEmpty();
        assertThat(conPatron("LIQUIDADOS_*.XLS").motivoDeshabilitado("LIQUIDADOS_B.XLS"))
                .isEmpty();
    }

    @Test
    @DisplayName("CP-015-02-3 Fuera de * y ?, el patrón se toma al pie de la letra: un punto no es un comodín")
    void patronLiteral() {
        LayoutDelPack layout = conPatron("A?.XLS");

        assertThat(layout.admiteNombre("A1.XLS")).isTrue();
        assertThat(layout.admiteNombre("A1XXLS")).isFalse();
        assertThat(conPatron("(A)+.XLS").admiteNombre("(A)+.XLS")).isTrue();
    }

    @Test
    @DisplayName("CP-015-02-4 Sin patrón, o con el patrón POR_CONFIRMAR, ningún nombre se admite")
    void sinPatron() {
        assertThat(conPatron(null).admiteNombre("LIQUIDADOS_A.XLS")).isFalse();
        assertThat(conPatron("POR_CONFIRMAR").admiteNombre("POR_CONFIRMAR")).isFalse();
        assertThat(conPatron("  ").admiteNombre("  ")).isFalse();
    }

    @Test
    @DisplayName(
            "CP-015-02-5 El pack común expone su layout del reporte de BC con su rol y sus campos en orden, sin patrón de nombre")
    void layoutsDelPackComun() {
        ContenidoPack comun = PacksDePrueba.leer(
                AmbitoPack.COMUN, BankPackLoader.CARPETA_COMUN, PacksDePrueba.CONFIG.resolve("common"));

        BankPack pack = new BankPackLoader(PacksDePrueba.esquemas())
                .cargar(comun, List.of(), "prueba")
                .comun()
                .orElseThrow();

        assertThat(pack.layouts())
                .extracting(LayoutDelPack::rol)
                .containsExactlyInAnyOrder(RolLayout.PARTIDAS_ABIERTAS, RolLayout.ESTADO_CUENTA);
        assertThat(pack.layouts())
                .filteredOn(layout -> layout.rol() == RolLayout.ESTADO_CUENTA)
                .singleElement()
                .as("el estado de cuenta provisional saca los 5 dígitos de la liquidación del concepto (AP-226)")
                .satisfies(layout -> assertThat(layout.campos())
                        .filteredOn(campo -> "numero_liquidacion_corto".equals(campo.destino()))
                        .singleElement()
                        .extracting(campo -> campo.transformaciones().stream()
                                .map(LayoutDelPack.Transformacion::tipo)
                                .toList())
                        .isEqualTo(List.of("regex_extraer", "ultimos_n_digitos")));
        assertThat(pack.layouts())
                .filteredOn(layout -> layout.rol() == RolLayout.PARTIDAS_ABIERTAS)
                .singleElement()
                .satisfies(layout -> {
                    assertThat(layout.ruta()).isEqualTo("layouts/erp-cxc-abiertas.yaml");
                    assertThat(layout.rol()).isEqualTo(RolLayout.PARTIDAS_ABIERTAS);
                    assertThat(layout.patronNombre()).isEmpty();
                    assertThat(layout.campos().getFirst())
                            .isEqualTo(new LayoutDelPack.CampoDelLayout(
                                    "Num. Lote",
                                    Optional.empty(),
                                    "lote",
                                    "string",
                                    Optional.empty(),
                                    true,
                                    false,
                                    false,
                                    List.of()));
                    assertThat(layout.campos())
                            .as("las 25 columnas del reporte real de AX (AP-260)")
                            .hasSize(25);
                    assertThat(layout.campos())
                            .as("solo la autorización repetida puede faltar, y no se usa (AP-412)")
                            .filteredOn(LayoutDelPack.CampoDelLayout::opcional)
                            .singleElement()
                            .satisfies(campo -> {
                                assertThat(campo.origen()).isEqualTo("Num. Autorización3");
                                assertThat(campo.destino()).isEqualTo("ignorar");
                            });
                    assertThat(layout.campos())
                            .filteredOn(campo -> !campo.origenConocido())
                            .extracting(LayoutDelPack.CampoDelLayout::destino)
                            .contains("autorizacion", "moneda")
                            .doesNotContain("valor_total");
                    assertThat(layout.campos())
                            .filteredOn(campo -> "valor_total".equals(campo.destino()))
                            .singleElement()
                            .as("el saldo a liquidar, confirmado con la salida para el ERP y con DC (AP-257, AP-260)")
                            .extracting(LayoutDelPack.CampoDelLayout::columna)
                            .isEqualTo(Optional.of("Importe para liquidar"));
                    assertThat(layout.campos())
                            .filteredOn(LayoutDelPack.CampoDelLayout::datoPersonal)
                            .extracting(LayoutDelPack.CampoDelLayout::origen)
                            .as("no se guardan en el registro original (PM-08)")
                            .containsExactlyInAnyOrder(
                                    "Texto de la transacción", "Texto de la transacción2", "Aprobado por");
                    assertThat(layout.archivo().formatoDeLectura()).contains("xlsx");
                    assertThat(layout.archivo().hojaIndice())
                            .as("«Hoja1», provisional (Q-101)")
                            .contains(0);
                    assertThat(layout.derivados())
                            .as("medio_pago sigue POR_CONFIRMAR y no se calcula")
                            .isEmpty();
                });
    }
}
