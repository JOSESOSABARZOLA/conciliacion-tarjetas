package com.veris.conciliacion.api.integracion.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchException;

import com.veris.conciliacion.api.integracion.BaseDeDatosDePrueba;
import com.veris.conciliacion.api.integracion.ConfiguracionDePrueba;
import com.veris.conciliacion.api.web.comun.ManejadorDeErrores;
import com.veris.conciliacion.api.web.comun.Problema;
import com.veris.conciliacion.batch.aplicacion.comun.RestriccionDelModelo;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import java.security.SecureRandom;
import java.sql.Connection;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Cada fila de la tabla de restricciones de {@code ERROR_HANDLING_DESIGN.md §4} (§9; TSK-009): la prueba viola la
 * restricción de verdad en PostgreSQL 18.7, con el rol de la aplicación, y comprueba cómo la traduce la API. El servicio
 * comprueba la regla antes de escribir, así que ninguna operación de la API llega a violarla: la excepción real se le da
 * al manejador de errores. Cada violación va en una transacción que se deshace; nada queda en la base compartida.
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
@ExtendWith(OutputCaptureExtension.class)
@DisplayName("Restricciones de la base de datos traducidas por su nombre (ERROR_HANDLING_DESIGN §4; TSK-009)")
class RestriccionesDelModeloTest {

    private static final SecureRandom AZAR = new SecureRandom();

    /** Un corte que no usa ninguna otra prueba; igual se deshace con su transacción. */
    private static final LocalDate DESDE = LocalDate.of(2199, 1, 6);

    /** Vales y partidas del estado de cuenta: son claves lógicas sin clave foránea (DEC-010); ninguno es real. */
    private static final long VALE = -900_001L;

    private static final long OTRO_VALE = -900_002L;
    private static final long PARTIDA_DEL_BANCO = -900_003L;

    private static final String DEFECTO = "Defecto: la base de datos rechazó la escritura por ";

    @DynamicPropertySource
    static void baseDeDatos(DynamicPropertyRegistry registro) {
        BaseDeDatosDePrueba.registrar(registro);
    }

    @Autowired
    private ManejadorDeErrores manejador;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transacciones;

    @Autowired
    private UsuarioQueryService usuarios;

    @Test
    @DisplayName("TSK-009 Cada restricción, índice y función de trigger que se reconoce existe con ese nombre en el"
            + " esquema (V001 a V011)")
    void nombresDelEsquema() {
        Set<String> restricciones = Arrays.stream(RestriccionDelModelo.values())
                .flatMap(valor -> valor.restricciones().stream())
                .collect(Collectors.toSet());
        Set<String> funciones = Arrays.stream(RestriccionDelModelo.values())
                .flatMap(valor -> valor.funciones().stream())
                .collect(Collectors.toSet());

        assertThat(jdbc.queryForList(
                        "SELECT conname FROM pg_constraint c JOIN pg_namespace n ON n.oid = c.connamespace"
                                + " WHERE n.nspname = 'conciliacion'"
                                + " UNION SELECT indexname FROM pg_indexes WHERE schemaname = 'conciliacion'",
                        String.class))
                .containsAll(restricciones);
        assertThat(jdbc.queryForList(
                        "SELECT p.proname FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace"
                                + " JOIN pg_trigger t ON t.tgfoid = p.oid WHERE n.nspname = 'conciliacion'",
                        String.class))
                .containsAll(funciones);
    }

    @Test
    @DisplayName("CP-SEC041-1 ux_archivos_hash se reconoce por su nombre: la ingesta lo responde como repetido, y si"
            + " llegara a la API sería un defecto, no un 409")
    void archivoRepetido(CapturedOutput salida) {
        Exception error = violar(f -> {
            String huella = huella();
            f.archivo("PARTIDAS_ABIERTAS_ERP", "RECIBIDO", null, huella);
            f.archivo("PARTIDAS_ABIERTAS_ERP", "RECIBIDO", null, huella);
        });

        assertThat(RestriccionDelModelo.de(error)).contains(RestriccionDelModelo.ARCHIVO_REPETIDO);
        esErrorTecnico(error, salida, DEFECTO + "ARCHIVO_REPETIDO");
    }

    @Test
    @DisplayName("CP-SEC041-2 ux_corr_en_ejecucion responde 409 CORRIDA_EN_CURSO")
    void corridaEnEjecucion() {
        Exception error = violar(f -> {
            long corte = f.corte(false);
            long carga = f.cargaProcesada();
            f.corrida(corte, carga, "EN_EJECUCION");
            f.corrida(corte, carga, "EN_EJECUCION");
        });

        responde(error, 409, "CORRIDA_EN_CURSO");
    }

    @Test
    @DisplayName("CP-SEC041-3 Los triggers de corte abierto e inmutable responden 409 PERIODO_CERRADO: cambiar un corte"
            + " cerrado, abrirle un error o lanzarle una corrida")
    void corteCerrado() {
        Exception cambiarlo = violar(f -> {
            long corte = f.corte(false);
            jdbc.update(
                    "UPDATE cortes SET estado = 'CERRADO', aprobado_por = ?, aprobado_at = now() WHERE id = ?",
                    f.usuario(),
                    corte);
            jdbc.update("UPDATE cortes SET fecha_hasta = fecha_hasta + 1 WHERE id = ?", corte);
        });
        Exception abrirleUnError = violar(f -> f.error(f.corte(true), VALE));
        Exception lanzarleUnaCorrida = violar(f -> f.corrida(f.corte(true), f.cargaProcesada(), "EN_EJECUCION"));

        responde(cambiarlo, 409, "PERIODO_CERRADO");
        responde(abrirleUnError, 409, "PERIODO_CERRADO");
        responde(lanzarleUnaCorrida, 409, "PERIODO_CERRADO");
    }

    @Test
    @DisplayName(
            "CP-SEC041-4 tg_corrida_carga_valida responde 409 TRANSICION_INVALIDA, como OPA-013 sin reporte del ERP"
                    + " (el diseño pide 422 sin código)")
    void cargaNoProcesada() {
        Exception error = violar(f -> f.corrida(
                f.corte(false), f.archivo("PARTIDAS_ABIERTAS_ERP", "RECIBIDO", null, huella()), "EN_EJECUCION"));

        responde(error, 409, "TRANSICION_INVALIDA");
    }

    @Test
    @DisplayName("CP-SEC041-5 tg_corrida_inmutable y tg_pbv_inmutable responden 409 TRANSICION_INVALIDA")
    void corridaYVersionInmutables() {
        Exception corrida = violar(f -> {
            long cancelada = f.corrida(f.corte(false), f.cargaProcesada(), "CANCELADA");
            jdbc.update("UPDATE corridas SET estado = 'EN_EJECUCION' WHERE id = ?", cancelada);
        });
        Exception version = violar(f -> {
            long publicada = f.version(1, DESDE);
            jdbc.update("UPDATE parametros_banco_version SET comentario = 'otro' WHERE id = ?", publicada);
        });

        responde(corrida, 409, "TRANSICION_INVALIDA");
        responde(version, 409, "TRANSICION_INVALIDA");
    }

    @Test
    @DisplayName("CP-SEC041-6 ux_match_tx_vivo y ux_match_cxc_vivo responden 409 TRANSICION_INVALIDA")
    void cruceVivo() {
        Exception valeCruzado = violar(f -> {
            long reporte = f.archivo("PARTIDAS_ABIERTAS_ERP", "RECIBIDO", null, huella());
            f.cruce(VALE, f.cuentaPorCobrar(reporte, 1));
            f.cruce(VALE, f.cuentaPorCobrar(reporte, 2));
        });
        Exception cuentaCruzada = violar(f -> {
            long reporte = f.archivo("PARTIDAS_ABIERTAS_ERP", "RECIBIDO", null, huella());
            CuentaPorCobrar cuenta = f.cuentaPorCobrar(reporte, 1);
            f.cruce(VALE, cuenta);
            f.cruce(OTRO_VALE, cuenta);
        });

        responde(valeCruzado, 409, "TRANSICION_INVALIDA");
        responde(cuentaCruzada, 409, "TRANSICION_INVALIDA");
    }

    @Test
    @DisplayName("CP-SEC041-7 ux_err_tx_abierto es un defecto: 500 ERROR_INTERNO genérico y la traza en el registro")
    void segundoErrorAbierto(CapturedOutput salida) {
        Exception error = violar(f -> {
            long corte = f.corte(false);
            f.error(corte, VALE);
            f.error(corte, VALE);
        });

        esErrorTecnico(error, salida, DEFECTO + "ERROR_ABIERTO_REPETIDO");
    }

    @Test
    @DisplayName("CP-SEC041-8 ck_err_descarte responde 400 PETICION_INVALIDA en el campo justificacion")
    void descarteSinJustificacion() {
        Exception error = violar(f -> jdbc.update(
                "UPDATE errores_conciliacion SET estado = 'DESCARTADO', resuelto_por = ?, resuelto_at = now(),"
                        + " justificacion = NULL WHERE id = ?",
                f.usuario(),
                f.error(f.corte(false), VALE)));

        Problema problema = responde(error, 400, "PETICION_INVALIDA");
        assertThat(problema.detalles()).extracting(Problema.Detalle::campo).containsExactly("justificacion");
    }

    @Test
    @DisplayName("CP-SEC041-9 ux_sobrante_tx_vivo responde 409 TRANSICION_INVALIDA")
    void sobranteVivo() {
        Exception error = violar(f -> {
            f.sobrante(VALE);
            f.sobrante(VALE);
        });

        responde(error, 409, "TRANSICION_INVALIDA");
    }

    @Test
    @DisplayName(
            "CP-SEC041-10 ux_expdet_tx, ux_expdet_sobrante y ux_expdet_pec responden 409 EXPORTACION_VIVA_EXISTENTE")
    void exportacionViva() {
        Exception vale = violar(f -> {
            long exportacion = f.exportacion(f.corte(false));
            f.linea(exportacion, "transaccion_id", VALE, 1);
            f.linea(exportacion, "transaccion_id", VALE, 2);
        });
        Exception sobrante = violar(f -> {
            long exportacion = f.exportacion(f.corte(false));
            long suyo = f.sobrante(VALE);
            f.linea(exportacion, "sobrante_id", suyo, 1);
            f.linea(exportacion, "sobrante_id", suyo, 2);
        });
        Exception partidaDelBanco = violar(f -> {
            long exportacion = f.exportacion(f.corte(false));
            f.linea(exportacion, "partida_estado_cuenta_id", PARTIDA_DEL_BANCO, 1);
            f.linea(exportacion, "partida_estado_cuenta_id", PARTIDA_DEL_BANCO, 2);
        });

        responde(vale, 409, "EXPORTACION_VIVA_EXISTENTE");
        responde(sobrante, 409, "EXPORTACION_VIVA_EXISTENTE");
        responde(partidaDelBanco, 409, "EXPORTACION_VIVA_EXISTENTE");
    }

    @Test
    @DisplayName(
            "CP-SEC041-11 ux_pbv_publicado_vigencia responde 409 TRANSICION_INVALIDA (el diseño pide 422 sin código"
                    + " propio)")
    void vigenciaSolapada() {
        Exception error = violar(f -> {
            f.version(1, DESDE);
            f.version(2, DESDE);
        });

        responde(error, 409, "TRANSICION_INVALIDA");
    }

    @Test
    @DisplayName("CP-SEC041-12 El correo repetido en usuarios responde 409 TRANSICION_INVALIDA (sin código propio hasta"
            + " PAP-13)")
    void correoRepetido() {
        Exception error = violar(f -> jdbc.update(
                "INSERT INTO usuarios (email, nombre, rol) SELECT email, 'Otro', 'ANALISTA' FROM usuarios WHERE id = ?",
                f.usuario()));

        responde(error, 409, "TRANSICION_INVALIDA");
    }

    @Test
    @DisplayName("CP-SEC041-13 ux_liq_numero es un defecto: 500 ERROR_INTERNO genérico y la traza en el registro")
    void liquidacionRepetida(CapturedOutput salida) {
        Exception error = violar(f -> {
            long corte = f.corte(false);
            long archivo = f.archivo("LIQUIDACION", "RECIBIDO", f.banco(), huella());
            f.liquidacion(archivo, corte);
            f.liquidacion(archivo, corte);
        });

        esErrorTecnico(error, salida, DEFECTO + "LIQUIDACION_REPETIDA");
    }

    @Test
    @DisplayName(
            "CP-SEC041-14 Los triggers de estado de cuenta inmutable y de cuadre del cruce bancario son un defecto:"
                    + " 500 ERROR_INTERNO genérico y la traza en el registro")
    void estadoDeCuentaYCruceBancario(CapturedOutput salida) throws Exception {
        Exception cruceDescuadrado = catchException(() -> new TransactionTemplate(transacciones)
                .executeWithoutResult(estado -> jdbc.update(
                        "INSERT INTO cruces_bancarios (banco_id, naturaleza, tipo, regla_aplicada, bank_pack_id,"
                                + " importe_liquidaciones, importe_movimientos, estado)"
                                + " VALUES (?, 'CREDITO', 'MANUAL', 'SINTETICA', ?, 1.00, 1.00, 'PROPUESTO')",
                        banco(),
                        packDelBanco())));

        esErrorTecnico(cruceDescuadrado, salida, DEFECTO + "CRUCE_BANCARIO_DESCUADRADO");
        esErrorTecnico(partidaDelBancoCambiada(), salida, DEFECTO + "ESTADO_DE_CUENTA_INMUTABLE");
    }

    @Test
    @DisplayName("CP-SEC041-15 El permiso denegado de V004 al borrar o cambiar la auditoría es un error técnico con su"
            + " alerta")
    void permisoDenegado(CapturedOutput salida) {
        Exception borrar = violar(f -> jdbc.update("DELETE FROM auditoria WHERE id = ?", VALE));
        Exception cambiar = violar(f -> jdbc.update("UPDATE auditoria SET contexto = NULL WHERE id = ?", VALE));

        esErrorTecnico(borrar, salida, "ALERTA: la base de datos negó un permiso a la aplicación (V004)");
        esErrorTecnico(cambiar, salida, "ALERTA: la base de datos negó un permiso a la aplicación (V004)");
    }

    /**
     * El rol de la aplicación solo puede cambiar el estado de conciliación (V004): cualquier otra columna la niega el
     * permiso antes que el trigger. El trigger es la barrera para quien sí tiene permiso, así que se prueba con el rol
     * dueño, en una transacción que se deshace.
     */
    private Exception partidaDelBancoCambiada() throws Exception {
        try (Connection conexion = BaseDeDatosDePrueba.conexionDelDueno()) {
            conexion.setAutoCommit(false);
            JdbcTemplate dueno = new JdbcTemplate(new SingleConnectionDataSource(conexion, true));
            try {
                dueno.execute("SET LOCAL search_path TO conciliacion");
                LocalDate hoy = LocalDate.now(ZoneId.of("America/Guayaquil"));
                dueno.queryForObject(
                        "SELECT fn_asegurar_particion_mensual('partidas_estado_cuenta', ?)::text", String.class, hoy);
                Long cuenta = dueno.queryForObject(
                        "INSERT INTO cuentas_bancarias (banco_id, numero_cuenta) VALUES (?, 'CTA-RESTRICCION')"
                                + " RETURNING id",
                        Long.class,
                        banco());
                Long archivo = dueno.queryForObject(
                        "INSERT INTO archivos_ingestados (tipo, origen, nombre_original, ruta_almacen, hash_sha256,"
                                + " tamano_bytes, created_by) VALUES ('ESTADO_CUENTA', 'CARGA_MANUAL', 'estado.xlsx',"
                                + " 'restriccion', ?, 1, ?) RETURNING id",
                        Long.class,
                        huella(),
                        usuarios.idDelSistema());
                Long partida = dueno.queryForObject(
                        "INSERT INTO partidas_estado_cuenta (archivo_id, cuenta_bancaria_id, nro_linea, fecha, tipo,"
                                + " valor, raw) VALUES (?, ?, 1, ?, 'CREDITO', 1.00, '{}') RETURNING id",
                        Long.class,
                        archivo,
                        cuenta,
                        hoy);
                return catchException(() ->
                        dueno.update("UPDATE partidas_estado_cuenta SET valor = valor + 1 WHERE id = ?", partida));
            } finally {
                conexion.rollback();
            }
        }
    }

    /** Ejecuta los pasos en una transacción que se deshace siempre, y devuelve el error con que la base los rechazó. */
    private Exception violar(Consumer<Filas> pasos) {
        Exception error = catchException(() -> new TransactionTemplate(transacciones).executeWithoutResult(estado -> {
            estado.setRollbackOnly();
            pasos.accept(new Filas());
        }));
        assertThat(error).as("la base de datos rechaza la escritura").isNotNull();
        return error;
    }

    private Problema responde(Exception error, int status, String codigo) {
        ResponseEntity<Problema> respuesta = manejador.inesperado(error);
        assertThat(respuesta.getStatusCode().value()).isEqualTo(status);
        Problema problema = Objects.requireNonNull(respuesta.getBody());
        assertThat(problema.status()).isEqualTo(status);
        assertThat(problema.codigo()).isEqualTo(codigo);
        assertThat(problema.quePaso()).isNotBlank();
        sinNadaInterno(problema);
        return problema;
    }

    private void esErrorTecnico(Exception error, CapturedOutput salida, String registro) {
        Problema problema = responde(error, 500, "ERROR_INTERNO");
        assertThat(problema.quePaso()).isEqualTo("Ocurrió un error inesperado");
        assertThat(salida.getAll()).contains("ERROR").contains(registro);
    }

    /** SEC-041: ni el nombre de la restricción, ni tablas, ni el texto de PostgreSQL llegan a quien usa la API. */
    private static void sinNadaInterno(Problema problema) {
        String visible = String.join(
                " ",
                problema.quePaso(),
                Objects.toString(problema.porQue(), ""),
                Objects.toString(problema.queHacer(), ""),
                Objects.toString(problema.detalles(), ""));
        assertThat(visible)
                .doesNotContainPattern("\\b(ux|ck|tg|fn)_")
                .doesNotContain("conciliacion.")
                .doesNotContain("SQL")
                .doesNotContain("violates")
                .doesNotContain("Exception");
    }

    private long banco() {
        return Objects.requireNonNull(jdbc.queryForObject("SELECT id FROM bancos WHERE codigo = 'diners'", Long.class));
    }

    private long packDelBanco() {
        return Objects.requireNonNull(jdbc.queryForObject(
                "SELECT id FROM bank_packs WHERE banco_id = ? ORDER BY id DESC LIMIT 1", Long.class, banco()));
    }

    private static String huella() {
        byte[] bytes = new byte[32];
        AZAR.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    /** Una cuenta por cobrar sintética: su id y su identidad. */
    private record CuentaPorCobrar(long id, String identidad) {}

    /** Las filas sintéticas mínimas de cada violación, con el rol de la aplicación y dentro de su transacción. */
    private final class Filas {

        long banco() {
            return RestriccionesDelModeloTest.this.banco();
        }

        long usuario() {
            return usuarios.idDelSistema();
        }

        long corte(boolean cerrado) {
            return id(
                    "INSERT INTO cortes (banco_id, fecha_desde, fecha_hasta, estado, aprobado_por, aprobado_at)"
                            + " VALUES (?, ?, ?, ?, ?, CASE WHEN ? THEN now() END) RETURNING id",
                    banco(),
                    DESDE,
                    DESDE.plusDays(6),
                    cerrado ? "CERRADO" : "ABIERTO",
                    cerrado ? usuario() : null,
                    cerrado);
        }

        long archivo(String tipo, String estado, Long bancoId, String huella) {
            Long pack = "PROCESADO".equals(estado)
                    ? jdbc.queryForObject(
                            "SELECT id FROM bank_packs WHERE ambito = 'COMUN' ORDER BY id DESC LIMIT 1", Long.class)
                    : null;
            return id(
                    "INSERT INTO archivos_ingestados (banco_id, bank_pack_id, tipo, origen, nombre_original,"
                            + " ruta_almacen, hash_sha256, tamano_bytes, estado, created_by)"
                            + " VALUES (?, ?, ?, 'CARGA_MANUAL', 'restriccion.xlsx', 'restriccion', ?, 1, ?, ?)"
                            + " RETURNING id",
                    bancoId,
                    pack,
                    tipo,
                    huella,
                    estado,
                    usuario());
        }

        /** Un reporte de cuentas por cobrar procesado, el que exige una corrida (tg_corrida_carga_valida). */
        long cargaProcesada() {
            return archivo("PARTIDAS_ABIERTAS_ERP", "PROCESADO", null, huella());
        }

        long corrida(long corte, long carga, String estado) {
            return id(
                    "INSERT INTO corridas (banco_id, bank_pack_id, pack_version, git_commit, pack_hash, schema_version,"
                            + " carga_reporte_id, corte_id, tipo, estado, created_by)"
                            + " SELECT banco_id, id, pack_version, git_commit, pack_hash, schema_version, ?, ?,"
                            + " 'CONCILIACION', ?, ? FROM bank_packs WHERE id = ? RETURNING id",
                    carga,
                    corte,
                    estado,
                    usuario(),
                    packDelBanco());
        }

        long error(long corte, long vale) {
            return id(
                    "INSERT INTO errores_conciliacion (transaccion_id, origen, corte_id, motivo, estado)"
                            + " VALUES (?, 'PERSONA', ?, 'SIN_REGISTRO', 'ABIERTO') RETURNING id",
                    vale,
                    corte);
        }

        long sobrante(long vale) {
            return id(
                    "INSERT INTO sobrantes (transaccion_id, origen, banco_liquidador_id, texto_transaccion, valor,"
                            + " estado) VALUES (?, 'PERSONA', ?, 'Sobrante sintético', 1.00, 'REGISTRADO') RETURNING id",
                    vale,
                    banco());
        }

        CuentaPorCobrar cuentaPorCobrar(long reporte, int linea) {
            String identidad = huella();
            long id = id(
                    "INSERT INTO partidas_abiertas_erp (archivo_id, nro_linea, valor, identidad_hash, identidad_regla)"
                            + " VALUES (?, ?, 1.00, ?, 'SINTETICA') RETURNING id",
                    reporte,
                    linea,
                    identidad);
            return new CuentaPorCobrar(id, identidad);
        }

        void cruce(long vale, CuentaPorCobrar cuenta) {
            jdbc.update(
                    "INSERT INTO matches (transaccion_id, partida_erp_id, identidad_hash, tipo, regla_aplicada,"
                            + " bank_pack_id, estado) VALUES (?, ?, ?, 'MANUAL', 'SINTETICA', ?, 'PROPUESTO')",
                    vale,
                    cuenta.id(),
                    cuenta.identidad(),
                    packDelBanco());
        }

        long exportacion(long corte) {
            return id(
                    "INSERT INTO exportaciones_erp (grupo_export, banco_id, corte_id, plantilla, fecha_contable,"
                            + " ruta_archivo, hash_sha256, total_lineas, total_valor, estado, bank_pack_id, created_by)"
                            + " VALUES (gen_random_uuid(), ?, ?, 'CXC', ?, 'restriccion.csv', ?, 0, 0, 'GENERADA', ?, ?)"
                            + " RETURNING id",
                    banco(),
                    corte,
                    DESDE,
                    huella(),
                    packDelBanco(),
                    usuario());
        }

        /** Una línea del archivo para el ERP con su único origen: un vale, un sobrante o una partida del banco. */
        void linea(long exportacion, String origen, long id, int numero) {
            if (!List.of("transaccion_id", "sobrante_id", "partida_estado_cuenta_id")
                    .contains(origen)) {
                throw new IllegalArgumentException(origen);
            }
            jdbc.update(
                    "INSERT INTO exportacion_detalle (exportacion_id, " + origen + ", nro_linea, contenido)"
                            + " VALUES (?, ?, ?, '{}')",
                    exportacion,
                    id,
                    numero);
        }

        /** Una versión publicada de los parámetros del banco, con su vigencia. */
        long version(int numero, LocalDate vigenteDesde) {
            jdbc.update(
                    "INSERT INTO parametros_banco (banco_id) VALUES (?) ON CONFLICT (banco_id) DO NOTHING", banco());
            return id(
                    "INSERT INTO parametros_banco_version (parametros_banco_id, version, bank_pack_id, contenido,"
                            + " contenido_hash, estado, vigente_desde, creado_por, publicado_por, publicado_at)"
                            + " SELECT id, ?, ?, '{}', ?, 'PUBLICADO', ?, ?, ?, now() FROM parametros_banco"
                            + " WHERE banco_id = ? RETURNING id",
                    9_000 + numero,
                    packDelBanco(),
                    huella(),
                    vigenteDesde,
                    usuario(),
                    usuario(),
                    banco());
        }

        void liquidacion(long archivo, long corte) {
            jdbc.update(
                    "INSERT INTO liquidaciones (banco_id, archivo_id, corte_id, numero_liquidacion, estado)"
                            + " VALUES (?, ?, ?, 'LIQ-SINTETICA', 'ABIERTA')",
                    banco(),
                    archivo,
                    corte);
        }

        private long id(String sentencia, Object... valores) {
            return Objects.requireNonNull(jdbc.queryForObject(sentencia, Long.class, valores));
        }
    }
}
