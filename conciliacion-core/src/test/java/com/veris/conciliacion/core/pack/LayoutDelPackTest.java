package com.veris.conciliacion.core.pack;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Los layouts de un pack, vistos por la ingesta (HU-015)")
class LayoutDelPackTest {

    private static LayoutDelPack conPatron(String patron) {
        return new LayoutDelPack(
                "layouts/prueba.yaml",
                "prueba",
                RolLayout.LIQUIDACION_ADQUIRENTE,
                Optional.ofNullable(patron),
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

        assertThat(pack.layouts()).singleElement().satisfies(layout -> {
            assertThat(layout.ruta()).isEqualTo("layouts/erp-cxc-abiertas.yaml");
            assertThat(layout.rol()).isEqualTo(RolLayout.PARTIDAS_ABIERTAS);
            assertThat(layout.patronNombre()).isEmpty();
            assertThat(layout.campos().getFirst())
                    .isEqualTo(new LayoutDelPack.CampoDelLayout(
                            "numeroLote",
                            Optional.empty(),
                            "lote",
                            "string",
                            Optional.empty(),
                            true,
                            false,
                            List.of()));
            assertThat(layout.campos())
                    .filteredOn(campo -> !campo.origenConocido())
                    .extracting(LayoutDelPack.CampoDelLayout::destino)
                    .contains("valor_total", "autorizacion");
            assertThat(layout.campos())
                    .filteredOn(campo -> "valor_total".equals(campo.destino()))
                    .singleElement()
                    .as("se lee con el nombre provisional de AP-188 mientras el origen siga por confirmar")
                    .extracting(LayoutDelPack.CampoDelLayout::columna)
                    .isEqualTo(Optional.of("importeLiquidar"));
            assertThat(layout.archivo().formatoDeLectura()).contains("xls");
            assertThat(layout.derivados())
                    .as("medio_pago sigue POR_CONFIRMAR y no se calcula")
                    .isEmpty();
        });
    }
}
