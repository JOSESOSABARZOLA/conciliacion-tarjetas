package com.veris.conciliacion.api.integracion.ingesta;

import static org.assertj.core.api.Assertions.assertThat;

import com.veris.conciliacion.api.integracion.BaseDeDatosDePrueba;
import com.veris.conciliacion.api.integracion.ConfiguracionDePrueba;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import com.veris.conciliacion.batch.jobs.ProgramacionRecepcion;
import com.veris.conciliacion.batch.jobs.RecepcionSftpJob;
import com.veris.conciliacion.core.puertos.AlmacenArchivos;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.step.StepExecution;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * La recepción automática por la carpeta que hace de SFTP (HU-001; FLN-01; DEC-059), como job de Spring Batch
 * (DEC-024). La programación tiene un intervalo de una hora, para que no se dispare sola durante la prueba: cada caso
 * lanza el job a mano. Archivos sintéticos, pendientes de validar con real.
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
            "conciliacion.recepcion.intervalo=PT1H"
        })
@DisplayName("Recepción automática por SFTP (HU-001)")
class RecepcionSftpServiceTest {

    /** La carpeta de esta ejecución; existe antes de arrancar, como en un despliegue. */
    private static final Path CARPETA = crear(Path.of("target", "recepcion-prueba-" + UUID.randomUUID()));

    private static final Path DINERS = crear(CARPETA.resolve("diners"));

    @DynamicPropertySource
    static void propiedades(DynamicPropertyRegistry registro) {
        BaseDeDatosDePrueba.registrar(registro);
        registro.add("conciliacion.recepcion.carpeta", CARPETA::toString);
    }

    @Autowired
    private ProgramacionRecepcion programacion;

    @Autowired
    private UsuarioQueryService usuarios;

    @Autowired
    private AlmacenArchivos almacen;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName(
            "CP-001-01-1 Un archivo nuevo en el SFTP queda recibido, validado y normalizado sin acción de una persona")
    void archivoNuevo() throws IOException {
        byte[] contenido = ArchivosSinteticos.liquidacion();
        Files.write(DINERS.resolve("LIQUIDADOS_NUEVO.XLS"), contenido);

        JobExecution ejecucion = programacion.lanzar();

        assertThat(ejecucion.getStatus()).isEqualTo(BatchStatus.COMPLETED);
        assertThat(resumen(ejecucion)).containsEntry("VALIDADO", 1);
        Map<String, Object> fila = jdbc.queryForMap(
                "SELECT id, origen, estado, created_by, total_registros FROM archivos_ingestados"
                        + " WHERE nombre_original = ?",
                "LIQUIDADOS_NUEVO.XLS");
        assertThat(fila.get("origen")).isEqualTo("SFTP");
        assertThat(fila.get("estado")).isEqualTo("VALIDADO");
        assertThat(fila.get("created_by")).isEqualTo(usuarios.idDelSistema());
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM transacciones_canonicas WHERE archivo_id = ?",
                        Integer.class,
                        fila.get("id")))
                .as("normalizado al validarse (AP-189)")
                .isPositive()
                .isEqualTo(fila.get("total_registros"));
    }

    @Test
    @DisplayName("CP-001-02-1 Un archivo ya recibido que sigue en el SFTP no se recibe por segunda vez")
    void archivoQueSigueAhi() throws IOException {
        Files.write(DINERS.resolve("LIQUIDADOS_SIGUE.XLS"), ArchivosSinteticos.excel());
        programacion.lanzar();
        int archivos = contar("SELECT count(*) FROM archivos_ingestados");
        int repetidos = contar("SELECT count(*) FROM auditoria WHERE accion = 'ARCHIVO_DUPLICADO'");

        JobExecution otraRevision = programacion.lanzar();

        assertThat(otraRevision.getStatus()).isEqualTo(BatchStatus.COMPLETED);
        assertThat(resumen(otraRevision)).isEmpty();
        assertThat(contar("SELECT count(*) FROM archivos_ingestados")).isEqualTo(archivos);
        assertThat(contar("SELECT count(*) FROM auditoria WHERE accion = 'ARCHIVO_DUPLICADO'"))
                .isEqualTo(repetidos);
    }

    @Test
    @DisplayName("CP-001-03-1 El origen no se toca y la copia conservada es idéntica a lo depositado")
    void origenIntactoYCopiaConservada() throws IOException {
        byte[] contenido = ArchivosSinteticos.excel();
        Path depositado = Files.write(DINERS.resolve("LIQUIDADOS_CONSERVA.XLS"), contenido);

        programacion.lanzar();

        assertThat(depositado).exists().hasBinaryContent(contenido);
        String ruta = jdbc.queryForObject(
                "SELECT ruta_almacen FROM archivos_ingestados WHERE nombre_original = ?",
                String.class,
                "LIQUIDADOS_CONSERVA.XLS");
        try (InputStream copia = almacen.abrir(ruta)) {
            assertThat(copia.readAllBytes()).isEqualTo(contenido);
        }
    }

    @Test
    @DisplayName("CP-001-05-1 Si el canal no responde, la revisión termina fallida y no se registra nada")
    void canalQueNoResponde() throws IOException {
        Path apartada = CARPETA.resolveSibling(CARPETA.getFileName() + "-apartada");
        Files.move(CARPETA, apartada);
        int archivos = contar("SELECT count(*) FROM archivos_ingestados");
        try {
            JobExecution ejecucion = programacion.lanzar();

            assertThat(ejecucion.getStatus()).isEqualTo(BatchStatus.FAILED);
            assertThat(contar("SELECT count(*) FROM archivos_ingestados")).isEqualTo(archivos);
        } finally {
            Files.move(apartada, CARPETA);
        }
    }

    @Test
    @DisplayName("DEC-024 Cada revisión es una ejecución nueva del job, registrada en el repositorio de Spring Batch")
    void cadaRevisionEsUnJob() {
        int antes =
                contar("SELECT count(*) FROM batch_job_instance WHERE job_name = '" + RecepcionSftpJob.NOMBRE + "'");

        programacion.lanzar();
        programacion.lanzar();

        assertThat(contar("SELECT count(*) FROM batch_job_instance WHERE job_name = '" + RecepcionSftpJob.NOMBRE + "'"))
                .isEqualTo(antes + 2);
    }

    private static Map<String, Integer> resumen(JobExecution ejecucion) {
        StepExecution paso = ejecucion.getStepExecutions().iterator().next();
        return paso.getExecutionContext().entrySet().stream()
                .filter(entrada -> entrada.getValue() instanceof Integer)
                .collect(java.util.stream.Collectors.toMap(Map.Entry::getKey, entrada -> (Integer) entrada.getValue()));
    }

    private int contar(String consulta) {
        return jdbc.queryForObject(consulta, Integer.class);
    }

    private static Path crear(Path carpeta) {
        try {
            return Files.createDirectories(carpeta);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
