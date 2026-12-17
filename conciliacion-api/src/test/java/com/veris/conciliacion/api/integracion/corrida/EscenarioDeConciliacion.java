package com.veris.conciliacion.api.integracion.corrida;

import static org.assertj.core.api.Assertions.assertThat;

import com.veris.conciliacion.api.integracion.ConfiguracionDePrueba;
import com.veris.conciliacion.api.integracion.ingesta.ArchivosSinteticos;
import com.veris.conciliacion.api.sinteticos.GeneradorDeSinteticos;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaService;
import com.veris.conciliacion.batch.aplicacion.corrida.Etapa;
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
        return preparar(salida, false);
    }

    /**
     * Lo mismo, con una entrega en la que un vale exacto no cumple DIN-14 (AP-293, D-P2 a): su voucher lo da
     * {@link GeneradorDeSinteticos#voucherQueNoCumpleLasFormulas}.
     */
    public Escenario prepararConUnValeQueNoCumpleLasFormulas(Path salida) throws IOException {
        return preparar(salida, true);
    }

    private Escenario preparar(Path salida, boolean conUnValeQueNoCumpleLasFormulas) throws IOException {
        LocalDate fechaCorte = ArchivosSinteticos.nuevoCorte();
        long semilla = ArchivosSinteticos.nuevaSemilla();
        Path packs = Path.of(ConfiguracionDePrueba.RUTA_PACKS);
        GeneradorDeSinteticos.Resultado sinteticos = GeneradorDeSinteticos.generar(packs, salida, fechaCorte, semilla);
        long zip = recibirEntrega(
                conUnValeQueNoCumpleLasFormulas
                        ? GeneradorDeSinteticos.entregaConUnValeQueNoCumpleLasFormulas(packs, fechaCorte, semilla)
                        : Files.readAllBytes(sinteticos.entrega()));
        long reporte = cargarReporte("reporte-bc.xlsx", Files.readAllBytes(sinteticos.reporteBc()));
        return new Escenario(zip, reporte, corteDe(zip), fechaCorte, semilla);
    }

    /** Recibe y valida una entrega de Diners en un ZIP. */
    public long recibirEntrega(byte[] entrega) {
        long zip = recibido("entrega.zip", TipoInsumo.LIQUIDACION, entrega);
        assertThat(ingesta.validar(zip)).isEqualTo(EstadoArchivo.VALIDADO);
        return zip;
    }

    /** El corte que el motor asignó a los archivos de una entrega. */
    public long corteDe(long zip) {
        return jdbc.queryForObject(
                "SELECT DISTINCT CAST(metadatos->>'corte_id' AS bigint) FROM archivos_ingestados"
                        + " WHERE archivo_padre_id = ?",
                Long.class,
                zip);
    }

    /** Caja registró lo que faltaba: se carga un reporte nuevo de BC, que pasa a ser el vigente (RF-018). */
    public long cargarReporteConElRegistroDeCaja(Escenario escenario) {
        return cargarReporte(
                "reporte-bc-con-registro.xlsx",
                GeneradorDeSinteticos.reporteBcConElRegistroDeCaja(
                        Path.of(ConfiguracionDePrueba.RUTA_PACKS), escenario.fechaCorte(), escenario.semilla()));
    }

    /** Lo mismo, pero caja digitó otra autorización: esos vales solo cruzan por el segundo nivel (AP-261). */
    public long cargarReporteConElRegistroDeCajaYOtraAutorizacion(Escenario escenario) {
        return cargarReporte(
                "reporte-bc-con-registro-y-otra-autorizacion.xlsx",
                GeneradorDeSinteticos.reporteBcConElRegistroDeCajaYOtraAutorizacion(
                        Path.of(ConfiguracionDePrueba.RUTA_PACKS), escenario.fechaCorte(), escenario.semilla()));
    }

    /** El reporte con una autorización mal digitada y una línea repetida pasa a ser el vigente (AP-261). */
    public long cargarReporteConNovedadesDeCaja(Escenario escenario) {
        return cargarReporte(
                "reporte-bc-con-novedades.xlsx",
                GeneradorDeSinteticos.reporteBcConNovedadesDeCaja(
                        Path.of(ConfiguracionDePrueba.RUTA_PACKS), escenario.fechaCorte(), escenario.semilla()));
    }

    /** El de las novedades de caja, con otra cuenta por cobrar candidata para el vale propuesto (AP-264). */
    public long cargarReporteConNovedadesDeCajaYOtraCandidata(Escenario escenario) {
        return cargarReporte(
                "reporte-bc-con-novedades-y-otra-candidata.xlsx",
                GeneradorDeSinteticos.reporteBcConNovedadesDeCajaYOtraCandidata(
                        Path.of(ConfiguracionDePrueba.RUTA_PACKS), escenario.fechaCorte(), escenario.semilla()));
    }

    /** El reporte con otra cuenta por cobrar de otro importe para un vale exacto pasa a ser el vigente (AP-266). */
    public long cargarReporteConOtraDeOtroImporte(Escenario escenario) {
        return cargarReporte(
                "reporte-bc-con-otra-de-otro-importe.xlsx",
                GeneradorDeSinteticos.reporteBcConOtraDeOtroImporte(
                        Path.of(ConfiguracionDePrueba.RUTA_PACKS), escenario.fechaCorte(), escenario.semilla()));
    }

    /** El reporte con un vale exacto registrado unos días después pasa a ser el vigente (AP-402). */
    public long cargarReporteConOtraFecha(Escenario escenario, int dias) {
        return cargarReporte(
                "reporte-bc-con-otra-fecha.xlsx",
                GeneradorDeSinteticos.reporteBcConOtraFecha(
                        Path.of(ConfiguracionDePrueba.RUTA_PACKS), escenario.fechaCorte(), escenario.semilla(), dias));
    }

    /** El reporte con un vale exacto registrado en dos líneas pasa a ser el vigente (AP-364). */
    public long cargarReporteConUnaEnVariasLineas(Escenario escenario) {
        return cargarReporte(
                "reporte-bc-con-una-en-varias-lineas.xlsx",
                GeneradorDeSinteticos.reporteBcConUnaEnVariasLineas(
                        Path.of(ConfiguracionDePrueba.RUTA_PACKS), escenario.fechaCorte(), escenario.semilla()));
    }

    /** El reporte con una cuenta por cobrar parecida para un vale sin registro pasa a ser el vigente (AP-276). */
    public long cargarReporteConUnaParecida(Escenario escenario) {
        return cargarReporte(
                "reporte-bc-con-una-parecida.xlsx",
                GeneradorDeSinteticos.reporteBcConUnaParecida(
                        Path.of(ConfiguracionDePrueba.RUTA_PACKS), escenario.fechaCorte(), escenario.semilla()));
    }

    /** Recibe, valida y carga un reporte de BC, que pasa a ser el vigente. */
    public long cargarReporte(String nombre, byte[] contenido) {
        long reporte = recibido(nombre, TipoInsumo.PARTIDAS_ABIERTAS_ERP, contenido);
        assertThat(ingesta.validar(reporte)).isEqualTo(EstadoArchivo.VALIDADO);
        assertThat(ingesta.cargarReporteErp(reporte)).isEqualTo(EstadoArchivo.PROCESADO);
        return reporte;
    }

    /**
     * Carga el estado de cuenta sintético del banco receptor para la entrega (AP-226), con una cuenta sintética de ese
     * banco, como la del perfil local.
     */
    public long cargarEstadoDeCuenta(Escenario escenario) {
        return cargarEstadoDeCuenta(
                "estado-cuenta-" + escenario.fechaCorte() + ".xlsx",
                GeneradorDeSinteticos.estadoDeCuentaDeLaEntrega(escenario.fechaCorte(), escenario.semilla()));
    }

    /** El estado de cuenta sintético con dos liquidaciones que cuadran al centavo y ninguna con otro monto (AP-372). */
    public long cargarEstadoDeCuentaSinDiferencia(Escenario escenario) {
        return cargarEstadoDeCuenta(
                "estado-cuenta-sin-diferencia-" + escenario.fechaCorte() + ".xlsx",
                GeneradorDeSinteticos.estadoDeCuentaSinDiferencia(escenario.fechaCorte(), escenario.semilla()));
    }

    private long cargarEstadoDeCuenta(String nombre, byte[] contenido) {
        Long receptor = jdbc.queryForObject("SELECT id FROM bancos WHERE codigo = 'pichincha'", Long.class);
        jdbc.update(
                "INSERT INTO cuentas_bancarias (banco_id, numero_cuenta, descripcion) VALUES (?, ?, ?)"
                        + " ON CONFLICT (banco_id, numero_cuenta) DO NOTHING",
                receptor,
                "CTA-SINTETICA-0001",
                "Cuenta sintética de las pruebas");
        long estado = recibido(nombre, TipoInsumo.ESTADO_CUENTA, contenido, "pichincha");
        assertThat(ingesta.validar(estado)).isEqualTo(EstadoArchivo.VALIDADO);
        ingesta.cargarEstadoCuenta(estado);
        return estado;
    }

    /** Un segundo estado de cuenta: el pago de la tercera liquidación partido en dos depósitos (AP-296). */
    public long cargarEstadoDeCuentaConPagoPartido(Escenario escenario) {
        long estado = recibido(
                "estado-cuenta-pago-partido-" + escenario.fechaCorte() + ".xlsx",
                TipoInsumo.ESTADO_CUENTA,
                GeneradorDeSinteticos.estadoDeCuentaConPagoPartido(escenario.fechaCorte(), escenario.semilla()),
                "pichincha");
        assertThat(ingesta.validar(estado)).isEqualTo(EstadoArchivo.VALIDADO);
        ingesta.cargarEstadoCuenta(estado);
        return estado;
    }

    /** Espera a que la corrida termine, como el panel mira el avance (HU-026). */
    public void esperar(long corrida) {
        esperar(corrida, ESPERA_MAXIMA);
    }

    private void esperar(long corrida, Duration esperaMaxima) {
        Instant limite = Instant.now().plus(esperaMaxima);
        while (estado(corrida).equals("EN_EJECUCION") && Instant.now().isBefore(limite)) {
            esperarUnPoco();
        }
    }

    /** Lanza la preparación del corte (etapa 1; AP-293) y espera a que termine. */
    public long prepararElCorte(Escenario escenario) {
        long corrida = corridas.lanzar(DINERS, escenario.corteId(), Etapa.PREPARAR, usuarios.idDelSistema())
                .corridaId();
        esperar(corrida);
        return corrida;
    }

    /**
     * Prepara el corte si tiene archivos por preparar, da por pagadas sus liquidaciones y lo concilia con las cuentas
     * por cobrar, esperando cada corrida como el panel mira el avance (HU-026; AP-293).
     *
     * @return la conciliación; o la preparación, si no se completó
     */
    public long conciliar(Escenario escenario) {
        return conciliar(escenario.corteId(), ESPERA_MAXIMA);
    }

    /** Lo mismo con un corte, esperando cada corrida como mucho lo que se le diga. */
    public long conciliar(long corteId, Duration esperaMaxima) {
        if (archivosPorPreparar(corteId) > 0) {
            long preparacion = corridas.lanzar(DINERS, corteId, Etapa.PREPARAR, usuarios.idDelSistema())
                    .corridaId();
            esperar(preparacion, esperaMaxima);
            if (!estado(preparacion).equals("COMPLETADA")) {
                return preparacion;
            }
        }
        darPorPagadas(corteId);
        long corrida = corridas.lanzar(DINERS, corteId, Etapa.CONCILIAR, usuarios.idDelSistema())
                .corridaId();
        esperar(corrida, esperaMaxima);
        return corrida;
    }

    /** Lanza la conciliación con las cuentas por cobrar (etapa 3) tal como está el banco, y espera a que termine. */
    public long conciliarConLasCuentasPorCobrar(long corteId) {
        long corrida = corridas.lanzar(DINERS, corteId, Etapa.CONCILIAR, usuarios.idDelSistema())
                .corridaId();
        esperar(corrida);
        return corrida;
    }

    /**
     * El banco pagó todas las liquidaciones del corte: las pruebas del cruce con las cuentas por cobrar no dependen del
     * estado de cuenta. Las del banco lo cargan, lo cruzan y lo confirman (EstadoDeCuentaTest).
     */
    public void darPorPagadas(long corteId) {
        jdbc.update(
                "UPDATE liquidaciones SET estado = 'CONCILIADA_BANCO',"
                        + " fecha_pago_real = coalesce(fecha_pago_real, fecha_pago_teorica, fecha_corte)"
                        + " WHERE corte_id = ? AND estado = 'ABIERTA'",
                corteId);
    }

    /** Los archivos de liquidación del corte que esperan su preparación: validados, o de una corrida que falló. */
    public int archivosPorPreparar(long corteId) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM archivos_ingestados WHERE tipo = 'LIQUIDACION'"
                        + " AND estado IN ('VALIDADO','ERROR_PROCESO') AND metadatos ->> 'corte_id' = ?",
                Integer.class,
                Long.toString(corteId));
    }

    public String estado(long corrida) {
        return jdbc.queryForObject("SELECT estado FROM corridas WHERE id = ?", String.class, corrida);
    }

    private long recibido(String nombre, TipoInsumo tipo, byte[] contenido) {
        return recibido(nombre, tipo, contenido, tipo.usaPackComun() ? null : DINERS);
    }

    private long recibido(String nombre, TipoInsumo tipo, byte[] contenido, String banco) {
        ResultadoRecepcion resultado = ingesta.recibir(new EntradaArchivo(
                nombre,
                OrigenArchivo.CARGA_MANUAL,
                tipo,
                banco,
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
