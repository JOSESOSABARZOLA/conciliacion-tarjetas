package com.veris.conciliacion.api.integracion.ingesta;

import static org.assertj.core.api.Assertions.assertThat;

import com.veris.conciliacion.api.integracion.BaseDeDatosDePrueba;
import com.veris.conciliacion.api.integracion.ConfiguracionDePrueba;
import com.veris.conciliacion.api.integracion.corrida.EscenarioDeConciliacion;
import com.veris.conciliacion.api.integracion.corrida.EscenarioDeConciliacion.Escenario;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaService;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaService;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import com.veris.conciliacion.batch.persistencia.ingesta.PartidaAbiertaErpRepository;
import com.veris.conciliacion.batch.persistencia.ingesta.PartidaAbiertaErpRepository.PartidaNueva;
import com.veris.conciliacion.batch.persistencia.ingesta.PartidaEstadoCuentaRepository;
import com.veris.conciliacion.batch.persistencia.ingesta.PartidaEstadoCuentaRepository.MovimientoNuevo;
import com.veris.conciliacion.batch.persistencia.voucher.VoucherRepository;
import com.veris.conciliacion.batch.persistencia.voucher.VoucherRepository.VoucherNuevo;
import com.veris.conciliacion.core.puertos.Reloj;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.sql.ResultSetMetaData;
import java.sql.Types;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Con el lote reescrito por el controlador (OPT-04 (a); AP-385), cada sentencia devuelve SUCCESS_NO_INFO (-2) en vez de
 * sus filas. Los repositorios que dicen cuántas filas entraron con {@code ON CONFLICT DO NOTHING} tienen que seguir
 * contando bien: las nuevas, sí; las repetidas, no. Cada prueba inserta en una transacción que se deshace al final.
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
@DisplayName("Lo insertado se cuenta bien con el lote reescrito (OPT-04 (a))")
class ConteoConLoteReescritoTest {

    /** Líneas que ningún archivo sintético tiene. */
    private static final int LINEA_NUEVA = 900_001;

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
    private PlatformTransactionManager transacciones;

    @Autowired
    private VoucherRepository vouchers;

    @Autowired
    private PartidaAbiertaErpRepository partidasErp;

    @Autowired
    private PartidaEstadoCuentaRepository movimientos;

    @TempDir
    private Path salida;

    @Autowired
    private Reloj reloj;

    /** Un corte preparado: sus vales normalizados y un reporte del ERP cargado. */
    private Escenario preparado() throws Exception {
        EscenarioDeConciliacion escenarios = new EscenarioDeConciliacion(ingesta, corridas, usuarios, jdbc);
        Escenario escenario = escenarios.preparar(salida);
        escenarios.prepararElCorte(escenario);
        return escenario;
    }

    @Test
    @DisplayName("OPT-04 (a) El controlador reescribe el lote: cada sentencia devuelve SUCCESS_NO_INFO")
    void elLoteSeReescribe() {
        int[] filas = enUnaTransaccionQueSeDeshace(() -> {
            jdbc.execute("CREATE TEMPORARY TABLE lote_de_prueba (n integer) ON COMMIT DROP");
            return jdbc.batchUpdate(
                    "INSERT INTO lote_de_prueba (n) VALUES (?)", List.of(new Object[] {1}, new Object[] {2}));
        });
        assertThat(filas).containsOnly(java.sql.Statement.SUCCESS_NO_INFO);
    }

    @Test
    @DisplayName("CP-015-01-3 Al registrar vales, cuenta los nuevos y no los que ya estaban")
    void vales() throws Exception {
        Escenario escenario = preparado();
        Map<String, Object> fila = fila(
                "SELECT * FROM transacciones_canonicas WHERE corte_id = ? ORDER BY id LIMIT 1", escenario.corteId());
        VoucherNuevo repetido = vale(fila, (Integer) fila.get("nro_linea"));
        VoucherNuevo nuevo = vale(fila, LINEA_NUEVA);
        VoucherNuevo otroNuevo = vale(fila, LINEA_NUEVA + 1);

        int entraron = enUnaTransaccionQueSeDeshace(() -> vouchers.insertar(List.of(repetido, nuevo, otroNuevo)));

        assertThat(entraron).isEqualTo(2);
    }

    @Test
    @DisplayName("CP-011-01-6 Al cargar el reporte del ERP, cuenta las partidas nuevas y no las que ya estaban")
    void partidasDelErp() throws Exception {
        Escenario escenario = preparado();
        Map<String, Object> fila = fila(
                "SELECT *, CAST(raw AS text) AS raw_texto, CAST(valores_originales AS text) AS originales_texto"
                        + " FROM partidas_abiertas_erp WHERE archivo_id = ? ORDER BY id LIMIT 1",
                escenario.reporte());
        PartidaNueva repetida = partida(fila, (Integer) fila.get("nro_linea"), (String) fila.get("identidad_hash"));
        // Con su propia identidad: dos partidas únicas de una carga no la comparten (ux_pax_carga_identidad)
        PartidaNueva nueva = partida(fila, LINEA_NUEVA, "f".repeat(64));

        int entraron = enUnaTransaccionQueSeDeshace(() -> partidasErp.insertar(List.of(repetida, nueva)));

        assertThat(entraron).isEqualTo(1);
    }

    @Test
    @DisplayName("CP-041-01-28 Al cargar un estado de cuenta, cuenta los movimientos nuevos y no los repetidos")
    void movimientosDelEstadoDeCuenta() throws Exception {
        // Todo en una transacción que se deshace: un movimiento entra una vez por cuenta (D-4), y uno que quedara
        // guardado haría pasar por repetidos los de otras pruebas
        long archivo = preparado().reporte();
        LocalDate hoy = reloj.hoy();

        int[] entraron = enUnaTransaccionQueSeDeshace(() -> {
            long cuenta = jdbc.queryForObject(
                    "INSERT INTO cuentas_bancarias (banco_id, numero_cuenta, descripcion)"
                            + " SELECT id, 'CTA-OPT-04', 'Cuenta de la prueba' FROM bancos WHERE codigo = 'pichincha'"
                            + " RETURNING id",
                    Long.class);
            MovimientoNuevo primero = movimiento(archivo, cuenta, LINEA_NUEVA, hoy, "0.07");
            MovimientoNuevo repetido = movimiento(archivo, cuenta, LINEA_NUEVA + 1, hoy, "0.07");
            MovimientoNuevo nuevo = movimiento(archivo, cuenta, LINEA_NUEVA + 2, hoy, "0.09");
            return new int[] {movimientos.insertar(List.of(primero)), movimientos.insertar(List.of(repetido, nuevo))};
        });

        assertThat(entraron).containsExactly(1, 1);
    }

    private <T> T enUnaTransaccionQueSeDeshace(java.util.function.Supplier<T> trabajo) {
        return new TransactionTemplate(transacciones).execute(estado -> {
            T resultado = trabajo.get();
            estado.setRollbackOnly();
            return resultado;
        });
    }

    private static VoucherNuevo vale(Map<String, Object> fila, int linea) {
        Map<String, Object> columnas = new HashMap<>();
        VoucherRepository.COLUMNAS_CANONICAS.forEach(columna -> columnas.put(columna, fila.get(columna)));
        return new VoucherNuevo(
                (Long) fila.get("archivo_id"),
                (Long) fila.get("banco_id"),
                (Long) fila.get("liquidacion_id"),
                (Long) fila.get("corte_id"),
                (Long) fila.get("bank_pack_id"),
                linea,
                columnas,
                (Boolean) fila.get("es_rechazo"),
                (String) fila.get("hash_linea"),
                "{}",
                "{}");
    }

    private static PartidaNueva partida(Map<String, Object> fila, int linea, String identidad) {
        Map<String, Object> columnas = new HashMap<>();
        PartidaAbiertaErpRepository.COLUMNAS.values().forEach(columna -> columnas.put(columna, fila.get(columna)));
        return new PartidaNueva(
                (Long) fila.get("archivo_id"),
                linea,
                columnas,
                identidad,
                (String) fila.get("identidad_regla"),
                (Boolean) fila.get("identidad_unica"),
                (String) fila.get("raw_texto"),
                (String) fila.get("originales_texto"));
    }

    /** Un crédito de prueba: dos con la misma fecha, valor y concepto en la misma cuenta son el mismo (D-4). */
    private static MovimientoNuevo movimiento(long archivo, long cuenta, int linea, LocalDate fecha, String valor) {
        return new MovimientoNuevo(
                archivo, cuenta, linea, fecha, "CREDITO", new BigDecimal(valor), "OPT-04 (a)", null, null, "{}");
    }

    /** La primera fila de una consulta, con las fechas como {@link LocalDate}, que es lo que reciben los repositorios. */
    private Map<String, Object> fila(String sql, Object... argumentos) {
        return jdbc.query(
                sql,
                resultado -> {
                    resultado.next();
                    ResultSetMetaData columnas = resultado.getMetaData();
                    Map<String, Object> fila = new HashMap<>();
                    for (int i = 1; i <= columnas.getColumnCount(); i++) {
                        fila.put(
                                columnas.getColumnLabel(i),
                                columnas.getColumnType(i) == Types.DATE
                                        ? resultado.getObject(i, LocalDate.class)
                                        : resultado.getObject(i));
                    }
                    return fila;
                },
                argumentos);
    }
}
