package com.veris.conciliacion.api.integracion.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.veris.conciliacion.api.integracion.BaseDeDatosDePrueba;
import com.veris.conciliacion.api.integracion.ConfiguracionDePrueba;
import com.veris.conciliacion.api.integracion.corrida.EscenarioDeConciliacion;
import com.veris.conciliacion.api.integracion.corrida.EscenarioDeConciliacion.Escenario;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaService;
import com.veris.conciliacion.batch.aplicacion.corrida.Etapa;
import com.veris.conciliacion.batch.aplicacion.corrida.LanzamientoNoValido;
import com.veris.conciliacion.batch.aplicacion.ingesta.EntradaArchivo;
import com.veris.conciliacion.batch.aplicacion.ingesta.EstadoArchivo;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaService;
import com.veris.conciliacion.batch.aplicacion.ingesta.OrigenArchivo;
import com.veris.conciliacion.batch.aplicacion.ingesta.ResultadoRecepcion;
import com.veris.conciliacion.batch.aplicacion.ingesta.TipoInsumo;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioService;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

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
@AutoConfigureMockMvc
@DisplayName("Un archivo anulado ya no se usa para nada y se puede volver a recibir (AP-321)")
class AnulacionDeArchivosTest {

    private static final String MOTIVO = "Se cargó el archivo equivocado";

    @DynamicPropertySource
    static void baseDeDatos(DynamicPropertyRegistry registro) {
        BaseDeDatosDePrueba.registrar(registro);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private UsuarioService usuarios;

    @Autowired
    private UsuarioQueryService usuariosConsulta;

    @Autowired
    private IngestaService ingesta;

    @Autowired
    private IngestaQueryService ingestaConsultas;

    @Autowired
    private CorridaService corridas;

    @Autowired
    private JdbcTemplate jdbc;

    @TempDir
    private Path salida;

    private EscenarioDeConciliacion escenarios() {
        return new EscenarioDeConciliacion(ingesta, corridas, usuariosConsulta, jdbc);
    }

    @Test
    @DisplayName("AP-321 Anulado el reporte del ERP vigente, sus partidas dejan de ser vigentes y no se concilia con"
            + " ninguno hasta cargar otro: el anterior no vuelve; el mismo archivo se puede volver a cargar")
    void reporteDelErp() throws Exception {
        Escenario escenario = escenarios().preparar(salida);
        escenarios().prepararElCorte(escenario);
        byte[] original = contenido(escenario.reporte());

        anular(escenario.reporte()).andExpect(status().isOk());

        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM partidas_abiertas_erp WHERE archivo_id = ? AND vigente",
                        Integer.class,
                        escenario.reporte()))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "SELECT CAST(contexto ->> 'partidas_retiradas' AS integer) FROM auditoria"
                                + " WHERE accion = 'ARCHIVO_ANULADO' AND registro_id = ?",
                        Integer.class,
                        escenario.reporte()))
                .isPositive();
        // Con el banco decidido, lo único que falta es el reporte (AP-411)
        escenarios().darPorPagadas(escenario.corteId());
        assertThatThrownBy(() -> corridas.lanzar(
                        EscenarioDeConciliacion.DINERS,
                        escenario.corteId(),
                        Etapa.CONCILIAR,
                        usuariosConsulta.idDelSistema()))
                .isInstanceOfSatisfying(
                        LanzamientoNoValido.class,
                        error -> assertThat(error.motivo()).isEqualTo(LanzamientoNoValido.Motivo.SIN_REPORTE_ERP));

        long otraVez = escenarios().cargarReporte("reporte-bc.xlsx", original);
        long corrida = escenarios().conciliar(escenario);
        assertThat(jdbc.queryForObject("SELECT estado FROM corridas WHERE id = ?", String.class, corrida))
                .isEqualTo("COMPLETADA");
        assertThat(jdbc.queryForObject("SELECT carga_reporte_id FROM corridas WHERE id = ?", Long.class, corrida))
                .isEqualTo(otraVez);
    }

    @Test
    @DisplayName("AP-321 Anulado un estado de cuenta, sus movimientos quedan anulados y sus cruces propuestos se"
            + " rechazan con el motivo; el mismo archivo se puede volver a cargar")
    void estadoDeCuenta() throws Exception {
        Escenario escenario = escenarios().preparar(salida);
        escenarios().prepararElCorte(escenario);
        long estado = escenarios().cargarEstadoDeCuenta(escenario);
        int movimientos = movimientosDe(estado);
        cruzar(escenario).andExpect(status().isOk());
        List<Long> propuestos = propuestosCon(estado);
        assertThat(propuestos).isNotEmpty();
        byte[] original = contenido(estado);

        anular(estado).andExpect(status().isOk());

        assertThat(jdbc.queryForList(
                        "SELECT DISTINCT estado_conciliacion FROM partidas_estado_cuenta WHERE archivo_id = ?",
                        String.class,
                        estado))
                .containsExactly("ANULADA");
        for (long cruce : propuestos) {
            assertThat(jdbc.queryForObject("SELECT estado FROM cruces_bancarios WHERE id = ?", String.class, cruce))
                    .isEqualTo("RECHAZADO");
            assertThat(jdbc.queryForObject(
                            "SELECT contexto ->> 'motivo' FROM auditoria"
                                    + " WHERE accion = 'CRUCE_BANCARIO_RECHAZADO' AND registro_id = ?",
                            String.class,
                            cruce))
                    .isEqualTo("Se anuló el archivo: " + MOTIVO);
        }

        long otraVez = recibir("estado-cuenta.xlsx", TipoInsumo.ESTADO_CUENTA, original, "pichincha");
        assertThat(ingesta.validar(otraVez)).isEqualTo(EstadoArchivo.VALIDADO);
        ingesta.cargarEstadoCuenta(otraVez);
        assertThat(movimientosDe(otraVez)).isEqualTo(movimientos);
    }

    @Test
    @DisplayName("AP-321 Un estado de cuenta con un cruce bancario confirmado no se anula, y no cambia nada")
    void estadoDeCuentaConfirmado() throws Exception {
        Escenario escenario = escenarios().preparar(salida);
        escenarios().prepararElCorte(escenario);
        long estado = escenarios().cargarEstadoDeCuenta(escenario);
        cruzar(escenario).andExpect(status().isOk());
        long cruce = propuestosCon(estado).getFirst();
        mvc.perform(post("/api/v1/cruces-bancarios/" + cruce + "/confirmar")
                        .with(UsuariosDePrueba.sesion(usuarios, "CONTADORA"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cuerpoDeConfirmacion(cruce)))
                .andExpect(status().isOk());

        anular(estado)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("TRANSICION_INVALIDA"))
                .andExpect(
                        jsonPath("$.quePaso").value(org.hamcrest.Matchers.containsString("cruce bancario confirmado")));

        assertThat(jdbc.queryForObject("SELECT estado FROM archivos_ingestados WHERE id = ?", String.class, estado))
                .isEqualTo("PROCESADO");
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM partidas_estado_cuenta WHERE archivo_id = ?"
                                + " AND estado_conciliacion = 'ANULADA'",
                        Integer.class,
                        estado))
                .isZero();
    }

    @Test
    @DisplayName("AP-321 Anulada una entrega cuya preparación no terminó, sus vales y sus liquidaciones quedan anulados"
            + " y sus errores, descartados con el motivo; la misma entrega se puede volver a recibir y preparar")
    void entregaSinPrepararDelTodo() throws Exception {
        Escenario escenario = escenarios().prepararConUnValeQueNoCumpleLasFormulas(salida);
        long preparacion = escenarios().prepararElCorte(escenario);
        // Una preparación que no terminó: su corrida no quedó completada y sus insumos, con error de proceso, pero lo
        // que
        // alcanzó a escribir sigue ahí
        jdbc.update("UPDATE corridas SET estado = 'ANULADA' WHERE id = ?", preparacion);
        jdbc.update(
                "UPDATE archivos_ingestados SET estado = 'ERROR_PROCESO' WHERE archivo_padre_id = ? AND estado = 'PROCESADO'",
                escenario.zip());
        int vales = valesDe(escenario.zip());
        int liquidaciones = liquidacionesDe(escenario.zip(), "ABIERTA");
        List<Long> errores = jdbc.queryForList(
                "SELECT e.id FROM errores_conciliacion e JOIN transacciones_canonicas t ON t.id = e.transaccion_id"
                        + " WHERE t.archivo_id IN (SELECT id FROM archivos_ingestados WHERE archivo_padre_id = ?)",
                Long.class,
                escenario.zip());
        assertThat(vales).isPositive();
        assertThat(liquidaciones).isPositive();
        assertThat(errores).isNotEmpty();
        byte[] entrega = contenido(escenario.zip());

        anular(escenario.zip()).andExpect(status().isOk());

        assertThat(jdbc.queryForList(
                        "SELECT DISTINCT estado FROM transacciones_canonicas"
                                + " WHERE archivo_id IN (SELECT id FROM archivos_ingestados WHERE archivo_padre_id = ?)",
                        String.class,
                        escenario.zip()))
                .containsExactly("ANULADA");
        assertThat(liquidacionesDe(escenario.zip(), "ANULADA")).isEqualTo(liquidaciones);
        for (long error : errores) {
            assertThat(jdbc.queryForMap("SELECT estado, justificacion FROM errores_conciliacion WHERE id = ?", error))
                    .containsEntry("estado", "DESCARTADO")
                    .containsEntry("justificacion", "Se anuló su archivo: " + MOTIVO);
        }

        long otraVez = escenarios().recibirEntrega(entrega);
        assertThat(jdbc.queryForList(
                        "SELECT DISTINCT estado FROM archivos_ingestados WHERE archivo_padre_id = ?",
                        String.class,
                        otraVez))
                .containsExactly("VALIDADO");
        long otraPreparacion = escenarios().prepararElCorte(escenario);
        assertThat(jdbc.queryForObject("SELECT estado FROM corridas WHERE id = ?", String.class, otraPreparacion))
                .isEqualTo("COMPLETADA");
        assertThat(valesDe(otraVez)).isEqualTo(vales);
        assertThat(liquidacionesDe(otraVez, "ABIERTA")).isEqualTo(liquidaciones);
    }

    private ResultActions anular(long archivo) throws Exception {
        return mvc.perform(post("/api/v1/archivos/" + archivo + "/anular")
                .with(UsuariosDePrueba.sesion(usuarios, "ANALISTA"))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"motivo\": \"" + MOTIVO + "\"}"));
    }

    private ResultActions cruzar(Escenario escenario) throws Exception {
        return mvc.perform(post("/api/v1/cortes/" + escenario.corteId() + "/estado-cuenta/cruzar")
                .with(UsuariosDePrueba.sesion(usuarios, "ANALISTA"))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"));
    }

    /** Sin diferencia, confirmar no pide justificación; con ella, sí (tolerancia cero, AP-277). */
    private String cuerpoDeConfirmacion(long cruce) {
        boolean cuadra =
                jdbc.queryForObject("SELECT diferencia = 0 FROM cruces_bancarios WHERE id = ?", Boolean.class, cruce);
        return cuadra ? "{}" : "{\"justificacion\": \"Diferencia sintética de la prueba\"}";
    }

    private byte[] contenido(long archivo) throws IOException {
        ByteArrayOutputStream copia = new ByteArrayOutputStream();
        ingestaConsultas.copiarContenido(archivo, copia);
        return copia.toByteArray();
    }

    private long recibir(String nombre, TipoInsumo tipo, byte[] contenido, String banco) {
        ResultadoRecepcion resultado = ingesta.recibir(new EntradaArchivo(
                nombre,
                OrigenArchivo.CARGA_MANUAL,
                tipo,
                banco,
                usuariosConsulta.idDelSistema(),
                new ByteArrayInputStream(contenido)));
        assertThat(resultado).isInstanceOf(ResultadoRecepcion.Recibido.class);
        return ((ResultadoRecepcion.Recibido) resultado).archivoId();
    }

    private List<Long> propuestosCon(long estado) {
        return jdbc.queryForList(
                "SELECT DISTINCT c.id FROM cruces_bancarios c"
                        + " JOIN cruce_bancario_partidas p ON p.cruce_bancario_id = c.id"
                        + " JOIN partidas_estado_cuenta m ON m.id = p.partida_estado_cuenta_id"
                        + " WHERE m.archivo_id = ? AND c.estado = 'PROPUESTO' ORDER BY c.id",
                Long.class,
                estado);
    }

    private int movimientosDe(long estado) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM partidas_estado_cuenta WHERE archivo_id = ?", Integer.class, estado);
    }

    private int valesDe(long zip) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM transacciones_canonicas"
                        + " WHERE archivo_id IN (SELECT id FROM archivos_ingestados WHERE archivo_padre_id = ?)",
                Integer.class,
                zip);
    }

    private int liquidacionesDe(long zip, String estado) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM liquidaciones WHERE estado = ?"
                        + " AND archivo_id IN (SELECT id FROM archivos_ingestados WHERE archivo_padre_id = ?)",
                Integer.class,
                estado,
                zip);
    }
}
