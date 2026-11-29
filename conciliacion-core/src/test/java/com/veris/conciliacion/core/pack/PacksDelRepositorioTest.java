package com.veris.conciliacion.core.pack;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La puerta de la construcción (TSK-015; ENGINEERING_PRINCIPLES §4): si un pack de {@code config/} no es válido,
 * {@code mvn verify} falla. Recorre las carpetas sin nombrar ningún banco (R-03): un pack nuevo queda cubierto solo.
 */
@DisplayName("Los packs del repositorio (TSK-015)")
class PacksDelRepositorioTest {

    @Test
    @DisplayName(
            "TSK-015 El pack común y todos los packs de config/banks/ pasan V1 a V12: uno inválido rompe la construcción")
    void packsDelRepositorioValidos() throws IOException {
        ContenidoPack comun = PacksDePrueba.leer(
                AmbitoPack.COMUN, BankPackLoader.CARPETA_COMUN, PacksDePrueba.CONFIG.resolve("common"));
        List<ContenidoPack> liquidadores = liquidadores();

        PackLoadReport reporte =
                new BankPackLoader(PacksDePrueba.esquemas()).cargar(comun, liquidadores, "prueba-de-la-construccion");

        assertThat(liquidadores).as("packs con bank.yaml en config/banks/").isNotEmpty();
        assertThat(reporte.deshabilitados()).as("packs inválidos y sus errores").isEmpty();
        assertThat(reporte.comun()).isPresent();
        assertThat(reporte.habilitados().keySet())
                .containsExactlyInAnyOrderElementsOf(
                        liquidadores.stream().map(ContenidoPack::carpeta).toList());
    }

    /** Las carpetas de {@code config/banks/} que ya tienen pack; las demás todavía son solo un esqueleto vacío. */
    private static List<ContenidoPack> liquidadores() throws IOException {
        try (Stream<Path> carpetas = Files.list(PacksDePrueba.CONFIG.resolve("banks"))) {
            return carpetas.filter(carpeta -> Files.isRegularFile(carpeta.resolve("bank.yaml")))
                    .sorted()
                    .map(carpeta -> PacksDePrueba.leer(
                            AmbitoPack.LIQUIDADOR, carpeta.getFileName().toString(), carpeta))
                    .toList();
        }
    }
}
