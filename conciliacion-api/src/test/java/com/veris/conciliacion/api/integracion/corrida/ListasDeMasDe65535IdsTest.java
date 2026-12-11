package com.veris.conciliacion.api.integracion.corrida;

import static org.assertj.core.api.Assertions.assertThat;

import com.veris.conciliacion.api.integracion.BaseDeDatosDePrueba;
import com.veris.conciliacion.api.integracion.ConfiguracionDePrueba;
import com.veris.conciliacion.api.integracion.corrida.EscenarioDeConciliacion.Escenario;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaService;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaService;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import com.veris.conciliacion.batch.persistencia.cruce.MatchRepository;
import com.veris.conciliacion.batch.persistencia.errores.ErrorConciliacionRepository;
import com.veris.conciliacion.batch.persistencia.estadocuenta.CruceBancarioRepository;
import com.veris.conciliacion.batch.persistencia.exportacion.ExportacionRepository;
import com.veris.conciliacion.batch.persistencia.ingesta.PartidaAbiertaErpRepository;
import com.veris.conciliacion.batch.persistencia.ingesta.PartidaEstadoCuentaRepository;
import com.veris.conciliacion.batch.persistencia.voucher.VoucherRepository;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.LongStream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Las consultas por lista de ids aceptan más de 65.535 ids (REN-20, REN-21; AP-336). Antes, {@code IN (:ids)} enviaba
 * un parámetro por id y PostgreSQL rechaza las sentencias con más de 65.535: la corrida de un corte de 72.000 vales
 * fallaba en el cruce.
 *
 * <p>Sobre un corte sintético conciliado, cada consulta se pide con sus ids reales más 70.000 ids que no existen
 * (negativos), y debe devolver lo mismo que con los ids reales solos. Datos sintéticos, pendientes de validar con real.
 */
@Tag("integracion")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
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
@DisplayName("Consultas con más de 65.535 ids (REN-20, REN-21; AP-336)")
class ListasDeMasDe65535IdsTest {

    /** Más que el máximo de parámetros de una sentencia de PostgreSQL (65.535). */
    private static final int IDS_QUE_NO_EXISTEN = 70_000;

    @DynamicPropertySource
    static void baseDeDatos(DynamicPropertyRegistry registro) {
        BaseDeDatosDePrueba.registrar(registro);
    }

    @Autowired
    private IngestaService ingesta;

    @Autowired
    private CorridaService corridas;

    @Autowired
    private UsuarioQueryService usuarios;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private VoucherRepository vouchers;

    @Autowired
    private MatchRepository matches;

    @Autowired
    private PartidaAbiertaErpRepository partidas;

    @Autowired
    private PartidaEstadoCuentaRepository movimientos;

    @Autowired
    private ErrorConciliacionRepository errores;

    @Autowired
    private CruceBancarioRepository crucesBancarios;

    @Autowired
    private ExportacionRepository exportaciones;

    private List<Long> vales;
    private List<Long> cruces;
    private List<Long> cuentasPorCobrar;
    private List<Long> movimientosDelBanco;
    private List<Long> erroresDelCorte;

    @BeforeAll
    void conciliarUnCorte() throws IOException {
        Path salida = Files.createTempDirectory("listas-de-ids");
        EscenarioDeConciliacion escenarios = new EscenarioDeConciliacion(ingesta, corridas, usuarios, jdbc);
        Escenario escenario = escenarios.preparar(salida);
        long estadoDeCuenta = escenarios.cargarEstadoDeCuenta(escenario);
        long corrida = escenarios.conciliar(escenario);
        assertThat(escenarios.estado(corrida)).isEqualTo("COMPLETADA");

        vales = ids("SELECT id FROM transacciones_canonicas WHERE corte_id = ? ORDER BY id", escenario.corteId());
        cruces = ids(
                "SELECT m.id FROM matches m JOIN transacciones_canonicas t ON t.id = m.transaccion_id"
                        + " WHERE t.corte_id = ? ORDER BY m.id",
                escenario.corteId());
        cuentasPorCobrar =
                ids("SELECT id FROM partidas_abiertas_erp WHERE archivo_id = ? ORDER BY id", escenario.reporte());
        movimientosDelBanco =
                ids("SELECT id FROM partidas_estado_cuenta WHERE archivo_id = ? ORDER BY id", estadoDeCuenta);
        erroresDelCorte =
                ids("SELECT id FROM errores_conciliacion WHERE corte_id = ? ORDER BY id", escenario.corteId());
        assertThat(vales).as("vales del corte").isNotEmpty();
        assertThat(cruces).as("cruces del corte").isNotEmpty();
        assertThat(cuentasPorCobrar).as("cuentas por cobrar de la carga").isNotEmpty();
        assertThat(movimientosDelBanco).as("movimientos del estado de cuenta").isNotEmpty();
        assertThat(erroresDelCorte).as("errores del corte").isNotEmpty();
    }

    @Test
    @DisplayName("CP-RNF003-2 Los vales a cruzar, por id, con más de 65.535 ids: los mismos que con los ids reales"
            + " (REN-20)")
    void valesACruzar() {
        assertThat(vouchers.aCruzarPorIds(conMuchos(vales))).isEqualTo(vouchers.aCruzarPorIds(vales));
    }

    @Test
    @DisplayName("CP-RNF003-3 Las demás consultas de vales con más de 65.535 ids: por id, causales de rechazo y datos"
            + " del sobrante; y el cambio de estado se puede enviar")
    void demasConsultasDeVales() {
        assertThat(vouchers.porIds(conMuchos(vales))).isEqualTo(vouchers.porIds(vales));
        assertThat(vouchers.causalesDeRechazo(conMuchos(vales))).isEqualTo(vouchers.causalesDeRechazo(vales));
        assertThat(vouchers.paraSobrante(conMuchos(vales))).isEqualTo(vouchers.paraSobrante(vales));
        assertThat(vouchers.cambiarEstado(conMuchos(List.of()), "NORMALIZADA", "CONCILIADA"))
                .isZero();
    }

    @Test
    @DisplayName("CP-RNF003-4 Los cruces de los vales con más de 65.535 ids: vivos, estados, rechazados y corridas")
    void cruces() {
        assertThat(matches.partidasVivas(conMuchos(vales))).isEqualTo(matches.partidasVivas(vales));
        assertThat(matches.matchesVivos(conMuchos(vales))).isEqualTo(matches.matchesVivos(vales));
        assertThat(matches.estadosVivos(conMuchos(vales))).isEqualTo(matches.estadosVivos(vales));
        assertThat(matches.rechazadosDe(conMuchos(vales))).isEqualTo(matches.rechazadosDe(vales));
        assertThat(matches.corridasDe(conMuchos(cruces))).isEqualTo(matches.corridasDe(cruces));
    }

    @Test
    @DisplayName("CP-RNF003-5 Las cuentas por cobrar y los movimientos del banco con más de 65.535 ids, y el cruce"
            + " bancario vivo de los movimientos (REN-21)")
    void cuentasPorCobrarYBanco() {
        assertThat(partidas.paraExportar(conMuchos(cuentasPorCobrar)))
                .isEqualTo(partidas.paraExportar(cuentasPorCobrar));
        assertThat(partidas.valores(conMuchos(cuentasPorCobrar))).isEqualTo(partidas.valores(cuentasPorCobrar));
        assertThat(movimientos.porIds(conMuchos(movimientosDelBanco)))
                .isEqualTo(movimientos.porIds(movimientosDelBanco));
        assertThat(crucesBancarios.liquidacionDelCruceVivo(conMuchos(movimientosDelBanco)))
                .isEqualTo(crucesBancarios.liquidacionDelCruceVivo(movimientosDelBanco));
    }

    @Test
    @DisplayName("CP-RNF003-6 Los errores y los documentos de los sobrantes con más de 65.535 ids; el paso a reproceso"
            + " se puede enviar")
    void erroresYSobrantes() {
        assertThat(errores.candidatos(conMuchos(erroresDelCorte))).isEqualTo(errores.candidatos(erroresDelCorte));
        assertThat(errores.pasarAReproceso(conMuchos(List.of()))).isZero();
        assertThat(exportaciones.documentosDeSobrantes(conMuchos(List.of()))).isEmpty();
    }

    /** Los ids reales más 70.000 que no existen: negativos, porque los ids de la base son positivos. */
    private static List<Long> conMuchos(List<Long> reales) {
        List<Long> todos = new ArrayList<>(reales);
        LongStream.rangeClosed(1, IDS_QUE_NO_EXISTEN).forEach(n -> todos.add(-n));
        return todos;
    }

    private List<Long> ids(String consulta, long valor) {
        return jdbc.queryForList(consulta, Long.class, valor);
    }
}
