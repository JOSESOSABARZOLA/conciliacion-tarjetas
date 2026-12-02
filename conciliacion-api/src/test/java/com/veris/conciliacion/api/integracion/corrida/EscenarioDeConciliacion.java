package com.veris.conciliacion.api.integracion.corrida;

import static org.assertj.core.api.Assertions.assertThat;

import com.veris.conciliacion.api.integracion.ConfiguracionDePrueba;
import com.veris.conciliacion.api.integracion.ingesta.ArchivosSinteticos;
import com.veris.conciliacion.api.sinteticos.GeneradorDeSinteticos;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaService;
import com.veris.conciliacion.batch.aplicacion.ingesta.EntradaArchivo;
import com.veris.conciliacion.batch.aplicacion.ingesta.EstadoArchivo;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaService;
import com.veris.conciliacion.batch.aplicacion.ingesta.OrigenArchivo;
import com.veris.conciliacion.batch.aplicacion.ingesta.ResultadoRecepcion;
import com.veris.conciliacion.batch.aplicacion.ingesta.TipoInsumo;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Lo que hay antes y después de conciliar en las pruebas: la entrega sintética de Diners de un corte propio, validada,
 * su reporte de BC, cargado, y la corrida del corte, terminada. La base de datos se comparte entre pruebas: cada
 * escenario usa su propio corte y su propia semilla.
 */
public final class EscenarioDeConciliacion {

    public static final String DINERS = "diners";

    private static final Duration ESPERA_MAXIMA = Duration.ofSeconds(60);

    private final IngestaService ingesta;
    private final CorridaService corridas;
    private final UsuarioQueryService usuarios;
    private final JdbcTemplate jdbc;

    public EscenarioDeConciliacion(
            IngestaService ingesta, CorridaService corridas, UsuarioQueryService usuarios, JdbcTemplate jdbc) {
        this.ingesta = ingesta;
        this.corridas = corridas;
        this.usuarios = usuarios;
        this.jdbc = jdbc;
    }

    /**
     * La entrega de un corte propio, validada, y su reporte de BC, cargado.
     *
     * @param fechaCorte y {@code semilla}: con qué se generó, para generar después el reporte con lo que faltaba
     */
    public record Escenario(long zip, long reporte, long corteId, LocalDate fechaCorte, long semilla) {}

    public Escenario preparar(Path salida) throws IOException {
        LocalDate fechaCorte = ArchivosSinteticos.nuevoCorte();
        long semilla = ArchivosSinteticos.nuevaSemilla();
        GeneradorDeSinteticos.Resultado sinteticos =
                GeneradorDeSinteticos.generar(Path.of(ConfiguracionDePrueba.RUTA_PACKS), salida, fechaCorte, semilla);
        long zip = recibido("entrega.zip", TipoInsumo.LIQUIDACION, Files.readAllBytes(sinteticos.entrega()));
        assertThat(ingesta.validar(zip)).isEqualTo(EstadoArchivo.VALIDADO);
        long reporte = recibido(
                "reporte-bc.xlsx", TipoInsumo.PARTIDAS_ABIERTAS_ERP, Files.readAllBytes(sinteticos.reporteBc()));
        assertThat(ingesta.validar(reporte)).isEqualTo(EstadoArchivo.VALIDADO);
        assertThat(ingesta.cargarReporteErp(reporte)).isEqualTo(EstadoArchivo.PROCESADO);
        Long corte = jdbc.queryForObject(
                "SELECT DISTINCT CAST(metadatos->>'corte_id' AS bigint) FROM archivos_ingestados"
                        + " WHERE archivo_padre_id = ?",
                Long.class,
                zip);
        return new Escenario(zip, reporte, corte, fechaCorte, semilla);
    }

    /** Caja registró lo que faltaba: se carga un reporte nuevo de BC, que pasa a ser el vigente (RF-018). */
    public long cargarReporteConElRegistroDeCaja(Escenario escenario) {
        long reporte = recibido(
                "reporte-bc-con-registro.xlsx",
                TipoInsumo.PARTIDAS_ABIERTAS_ERP,
                GeneradorDeSinteticos.reporteBcConElRegistroDeCaja(
                        Path.of(ConfiguracionDePrueba.RUTA_PACKS), escenario.fechaCorte(), escenario.semilla()));
        assertThat(ingesta.validar(reporte)).isEqualTo(EstadoArchivo.VALIDADO);
        assertThat(ingesta.cargarReporteErp(reporte)).isEqualTo(EstadoArchivo.PROCESADO);
        return reporte;
    }

    /** Espera a que la corrida termine, como el panel mira el avance (HU-026). */
    public void esperar(long corrida) {
        Instant limite = Instant.now().plus(ESPERA_MAXIMA);
        while (estado(corrida).equals("EN_EJECUCION") && Instant.now().isBefore(limite)) {
            esperarUnPoco();
        }
    }

    /** Lanza la corrida y espera a que su job termine, como el panel mira el avance (HU-026). */
    public long conciliar(Escenario escenario) {
        long corrida = corridas.lanzar(DINERS, escenario.corteId(), usuarios.idDelSistema())
                .corridaId();
        Instant limite = Instant.now().plus(ESPERA_MAXIMA);
        while (estado(corrida).equals("EN_EJECUCION") && Instant.now().isBefore(limite)) {
            esperarUnPoco();
        }
        return corrida;
    }

    public String estado(long corrida) {
        return jdbc.queryForObject("SELECT estado FROM corridas WHERE id = ?", String.class, corrida);
    }

    private long recibido(String nombre, TipoInsumo tipo, byte[] contenido) {
        ResultadoRecepcion resultado = ingesta.recibir(new EntradaArchivo(
                nombre,
                OrigenArchivo.CARGA_MANUAL,
                tipo,
                tipo.usaPackComun() ? null : DINERS,
                usuarios.idDelSistema(),
                new ByteArrayInputStream(contenido)));
        assertThat(resultado).isInstanceOf(ResultadoRecepcion.Recibido.class);
        return ((ResultadoRecepcion.Recibido) resultado).archivoId();
    }

    private static void esperarUnPoco() {
        try {
            Thread.sleep(Duration.ofMillis(100));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
