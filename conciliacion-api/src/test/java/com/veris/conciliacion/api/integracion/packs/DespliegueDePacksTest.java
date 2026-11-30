package com.veris.conciliacion.api.integracion.packs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.veris.conciliacion.api.integracion.BaseDeDatosDePrueba;
import com.veris.conciliacion.api.integracion.ConfiguracionDePrueba;
import com.veris.conciliacion.batch.aplicacion.parametros.BankPackQueryService;
import com.veris.conciliacion.batch.aplicacion.parametros.DespliegueDePacks;
import com.veris.conciliacion.batch.aplicacion.parametros.PackDesplegado;
import com.veris.conciliacion.batch.aplicacion.parametros.ResultadoDespliegue;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * El despliegue de los packs al arrancar (HU-060, la parte de los packs; AP-186), sobre PostgreSQL 18.7 real. Los
 * casos con packs rotos trabajan sobre una copia de {@code config/} en una carpeta temporal.
 */
@Tag("integracion")
@SpringBootTest(
        properties = {
            ConfiguracionDePrueba.ALMACEN,
            ConfiguracionDePrueba.PACKS_RUTA,
            ConfiguracionDePrueba.PACKS_COMMIT,
            ConfiguracionDePrueba.ENTRADA_TAMANO,
            ConfiguracionDePrueba.ENTRADA_FILAS,
            ConfiguracionDePrueba.ENTRADA_MIEMBROS,
            ConfiguracionDePrueba.ENTRADA_DESCOMPRIMIDO,
            ConfiguracionDePrueba.ENTRADA_RELACION,
            ConfiguracionDePrueba.CORRIDA_BLOQUE
        })
@DisplayName("Despliegue de los packs al arrancar (HU-060)")
class DespliegueDePacksTest {

    private static final Path CONFIG = Path.of(ConfiguracionDePrueba.RUTA_PACKS);
    private static final String COMMIT = ConfiguracionDePrueba.COMMIT_PACKS;
    private static final String DINERS = "diners";
    private static final String GUAYAQUIL = "guayaquil";

    @DynamicPropertySource
    static void baseDeDatos(DynamicPropertyRegistry registro) {
        BaseDeDatosDePrueba.registrar(registro);
    }

    @Autowired
    private DespliegueDePacks despliegue;

    @Autowired
    private BankPackQueryService packs;

    @Autowired
    private JdbcTemplate jdbc;

    @TempDir
    private Path temporal;

    /** Cada caso deja como vigente el despliegue de los packs del repositorio. */
    @AfterEach
    void restaurar() {
        despliegue.desplegar(CONFIG, COMMIT);
    }

    @Test
    @DisplayName("HU-060 Al arrancar, el pack común y el de Diners quedan en bank_packs, con su commit y su huella")
    void alArrancar() {
        PackDesplegado comun = packs.comun().orElseThrow();
        PackDesplegado diners = packs.packDe(DINERS).orElseThrow();

        assertThat(fila(comun, "ambito")).isEqualTo("COMUN");
        assertThat(fila(comun, "banco_id")).isNull();
        assertThat(fila(diners, "ambito")).isEqualTo("LIQUIDADOR");
        assertThat(fila(diners, "banco_id"))
                .isEqualTo(jdbc.queryForObject("SELECT id::text FROM bancos WHERE codigo = 'diners'", String.class));
        // La versión de config/banks/diners/bank.yaml: sube con cada cambio del pack
        assertThat(fila(diners, "pack_version"))
                .isEqualTo(diners.pack().ref().packVersion())
                .matches("\\d+\\.\\d+\\.\\d+");
        assertThat(fila(diners, "git_commit")).isEqualTo(COMMIT);
        assertThat(fila(diners, "pack_hash")).isEqualTo(diners.pack().ref().packHash());
        assertThat(jdbc.queryForObject(
                        "SELECT config->>'ambito' FROM bank_packs WHERE id = ?", String.class, diners.bankPackId()))
                .isEqualTo("LIQUIDADOR");
        assertThat(eventosDesplegado(diners)).isEqualTo(1);
        assertThat(eventosDesplegado(comun)).isEqualTo(1);
    }

    @Test
    @DisplayName("HU-060 Volver a desplegar el mismo contenido no escribe nada: reutiliza la fila por su huella")
    void redespliegueSinCambios() {
        int filasAntes = contar("SELECT count(*) FROM bank_packs");
        int eventosAntes = contar("SELECT count(*) FROM auditoria WHERE accion = 'PACK_DESPLEGADO'");
        long idAntes = packs.packDe(DINERS).orElseThrow().bankPackId();

        ResultadoDespliegue resultado = despliegue.desplegar(CONFIG, "otro-commit");

        assertThat(resultado.habilitados().get(DINERS).bankPackId()).isEqualTo(idAntes);
        assertThat(contar("SELECT count(*) FROM bank_packs")).isEqualTo(filasAntes);
        assertThat(contar("SELECT count(*) FROM auditoria WHERE accion = 'PACK_DESPLEGADO'"))
                .isEqualTo(eventosAntes);
    }

    @Test
    @DisplayName("CP-RNF014-1 Un pack inválido deshabilita solo su banco: los demás se despliegan")
    void packInvalidoAislado() throws IOException {
        Path copia = copiarConfig();
        Path otro = Files.createDirectories(copia.resolve("banks").resolve(GUAYAQUIL));
        Files.writeString(otro.resolve("bank.yaml"), "banco: [sin cerrar", StandardCharsets.UTF_8);

        ResultadoDespliegue resultado = despliegue.desplegar(copia, COMMIT);

        assertThat(resultado.habilitados()).containsOnlyKeys(DINERS);
        assertThat(resultado.deshabilitados()).containsOnlyKeys(GUAYAQUIL);
        assertThat(resultado.deshabilitados().get(GUAYAQUIL))
                .anySatisfy(e -> assertThat(e.reglaId()).isEqualTo("V1"));
        assertThat(packs.packDe(GUAYAQUIL)).isEmpty();
        assertThat(packs.packDe(DINERS)).isPresent();
    }

    @Test
    @DisplayName("AP-186 La misma versión con otro contenido deshabilita el pack: un cambio sube pack_version")
    void mismaVersionOtroContenido() throws IOException {
        Path copia = copiarConfig();
        Path matching = copia.resolve("banks").resolve(DINERS).resolve("matching.yaml");
        Files.writeString(
                matching,
                Files.readString(matching).replace("nivel_conciliacion: liquidacion", "nivel_conciliacion: voucher"));
        int filasAntes = contar("SELECT count(*) FROM bank_packs");

        ResultadoDespliegue resultado = despliegue.desplegar(copia, COMMIT);

        assertThat(resultado.habilitados()).doesNotContainKey(DINERS);
        assertThat(resultado.deshabilitados().get(DINERS))
                .anySatisfy(e -> assertThat(e.mensaje()).contains("sube pack_version"));
        assertThat(contar("SELECT count(*) FROM bank_packs")).isEqualTo(filasAntes);
    }

    @Test
    @DisplayName("HU-060 Un pack de un banco que no está en el catálogo no se despliega")
    void bancoFueraDelCatalogo() throws IOException {
        Path copia = copiarConfig();
        Path origen = copia.resolve("banks").resolve(DINERS);
        Path nuevo = copia.resolve("banks").resolve("banco-nuevo");
        copiar(origen, nuevo);
        Path bank = nuevo.resolve("bank.yaml");
        Files.writeString(bank, Files.readString(bank).replace("id: diners", "id: banco-nuevo"));

        ResultadoDespliegue resultado = despliegue.desplegar(copia, COMMIT);

        assertThat(resultado.habilitados()).containsOnlyKeys(DINERS);
        assertThat(resultado.deshabilitados().get("banco-nuevo"))
                .anySatisfy(e -> assertThat(e.mensaje()).contains("catálogo de bancos"));
    }

    @Test
    @DisplayName("V8 Un layout que declara un plugin de parser que no existe deshabilita su pack")
    void pluginInexistente() throws IOException {
        Path copia = copiarConfig();
        Path layout = copia.resolve("banks").resolve(DINERS).resolve("layouts").resolve("sftp-liquidacion.yaml");
        Files.writeString(
                layout,
                Files.readString(layout)
                        .replace("  tiene_cabecera: true", "  tiene_cabecera: true\n  parser_plugin: inexistente"));

        ResultadoDespliegue resultado = despliegue.desplegar(copia, COMMIT);

        assertThat(resultado.deshabilitados().get(DINERS)).anySatisfy(e -> {
            assertThat(e.reglaId()).isEqualTo("V8");
            assertThat(e.archivo()).isEqualTo("banks/diners/layouts/sftp-liquidacion.yaml");
        });
    }

    @Test
    @DisplayName("HU-060 Sin la carpeta de los packs no se puede desplegar")
    void sinCarpeta() {
        assertThatThrownBy(() -> despliegue.desplegar(temporal.resolve("no-existe"), COMMIT))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("No existe la carpeta de los packs");
    }

    private String fila(PackDesplegado pack, String columna) {
        return jdbc.queryForObject(
                "SELECT " + columna + "::text FROM bank_packs WHERE id = ?", String.class, pack.bankPackId());
    }

    private int eventosDesplegado(PackDesplegado pack) {
        return contar("SELECT count(*) FROM auditoria WHERE accion = 'PACK_DESPLEGADO' AND tabla = 'bank_packs'"
                + " AND registro_id = " + pack.bankPackId());
    }

    private int contar(String consulta) {
        return jdbc.queryForObject(consulta, Integer.class);
    }

    private Path copiarConfig() throws IOException {
        Path copia = temporal.resolve("config");
        copiar(CONFIG, copia);
        return copia;
    }

    private static void copiar(Path origen, Path destino) throws IOException {
        try (Stream<Path> rutas = Files.walk(origen)) {
            for (Path ruta : rutas.toList()) {
                Path objetivo = destino.resolve(origen.relativize(ruta).toString());
                if (Files.isDirectory(ruta)) {
                    Files.createDirectories(objetivo);
                } else {
                    Files.copy(ruta, objetivo);
                }
            }
        }
    }
}
