package com.veris.conciliacion.api.integracion.ingesta;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import com.veris.conciliacion.api.integracion.BaseDeDatosDePrueba;
import com.veris.conciliacion.api.integracion.ConfiguracionDePrueba;
import com.veris.conciliacion.api.sinteticos.GeneradorDeSinteticos;
import com.veris.conciliacion.batch.almacen.AlmacenArchivosVolumen;
import com.veris.conciliacion.batch.aplicacion.ingesta.EntradaArchivo;
import com.veris.conciliacion.batch.aplicacion.ingesta.EstadoArchivo;
import com.veris.conciliacion.batch.aplicacion.ingesta.FilasObservadasQueryService;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaService;
import com.veris.conciliacion.batch.aplicacion.ingesta.OrigenArchivo;
import com.veris.conciliacion.batch.aplicacion.ingesta.ResultadoRecepcion;
import com.veris.conciliacion.batch.aplicacion.ingesta.TipoInsumo;
import com.veris.conciliacion.batch.aplicacion.parametros.BankPackQueryService;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import com.veris.conciliacion.core.canonical.IdentidadDePartida;
import com.veris.conciliacion.core.canonical.Money;
import com.veris.conciliacion.core.comun.TransicionInvalida;
import com.veris.conciliacion.core.puertos.AlmacenArchivos;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.FormulaError;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * La ingesta de archivos (HU-002, HU-003 en el servicio, HU-015 en el ZIP; DEC-014) sobre PostgreSQL 18.7 real, con los
 * packs del repositorio. Archivos sintéticos, pendientes de validar con real.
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
@DisplayName("Ingesta de archivos (HU-002, HU-003, HU-015)")
class IngestaServiceTest {

    private static final String DINERS = "diners";
    private static final String SIN_PACK = "guayaquil";
    /** Una semilla que no usa ninguna otra prueba: la base de datos se comparte y las huellas no se repiten. */
    private static final long SEMILLA_PROPIA = 4242L;

    @DynamicPropertySource
    static void baseDeDatos(DynamicPropertyRegistry registro) {
        BaseDeDatosDePrueba.registrar(registro);
    }

    @Autowired
    private IngestaService ingesta;

    @Autowired
    private AlmacenArchivos almacen;

    @Autowired
    private AlmacenQuePuedeFallar almacenQuePuedeFallar;

    @Autowired
    private UsuarioQueryService usuarios;

    @Autowired
    private BankPackQueryService packs;

    @Autowired
    private FilasObservadasQueryService filasObservadas;

    @Autowired
    private JdbcTemplate jdbc;

    @AfterEach
    void almacenDisponible() {
        almacenQuePuedeFallar.fallar.set(false);
        almacenQuePuedeFallar.fallarAlAbrir.set(false);
    }

    @Test
    @DisplayName("CP-002-01-1 Un archivo recibido queda guardado byte a byte, con su huella, origen, fecha y hora")
    void copiaIdentica() throws IOException {
        byte[] contenido = ArchivosSinteticos.excel();

        long id = recibido(liquidacion("LIQUIDADOS_A.XLS", contenido));

        Map<String, Object> fila = fila(id);
        assertThat(fila.get("estado")).isEqualTo("RECIBIDO");
        assertThat(fila.get("origen")).isEqualTo("SFTP");
        assertThat(fila.get("hash_sha256")).isEqualTo(sha256(contenido));
        assertThat(fila.get("tamano_bytes")).isEqualTo((long) contenido.length);
        assertThat(fila.get("recibido_at")).isNotNull();
        try (InputStream copia = almacen.abrir((String) fila.get("ruta_almacen"))) {
            assertThat(copia.readAllBytes()).isEqualTo(contenido);
        }
        assertThat(auditorias("ARCHIVO_INGESTADO", id)).isOne();
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    @DisplayName("CP-SEC101-2 La recepción y la validación de un archivo se registran con su id, tipo, origen, tamaño,"
            + " huella y resultado, nunca con su nombre original (RLG-06)")
    void registroSinNombreOriginal(CapturedOutput salida) {
        byte[] valido = ArchivosSinteticos.liquidacion();
        byte[] ilegible = ArchivosSinteticos.excel();

        long validado = recibido(liquidacion("NOMBRE-ORIGINAL-VALIDO.XLS", valido));
        long rechazado = recibido(liquidacion("NOMBRE-ORIGINAL-ILEGIBLE.XLS", ilegible));
        assertThat(ingesta.validar(validado)).isEqualTo(EstadoArchivo.VALIDADO);
        assertThat(ingesta.validar(rechazado)).isEqualTo(EstadoArchivo.RECHAZADO);
        ResultadoRecepcion repetido = ingesta.recibir(liquidacion("NOMBRE-ORIGINAL-REPETIDO.XLS", valido));
        assertThat(repetido).isInstanceOf(ResultadoRecepcion.Duplicado.class);

        assertThat(salida.getOut())
                .contains("Archivo " + validado + " recibido (RLG-06): tipo LIQUIDACION, origen SFTP, " + valido.length
                        + " bytes, huella " + sha256(valido))
                .contains("Archivo " + validado + " validado (RLG-06): tipo LIQUIDACION, pack ")
                .contains("Archivo " + rechazado + " rechazado (RLG-06): tipo LIQUIDACION")
                .contains("Archivo repetido (RLG-06): origen SFTP, huella " + sha256(valido) + ", igual al archivo "
                        + validado)
                .doesNotContain("NOMBRE-ORIGINAL");
    }

    @Test
    @DisplayName("CP-002-03-1 Un archivo idéntico no se registra otra vez: dice cuál es el original y cuándo llegó")
    void repetido() {
        byte[] contenido = ArchivosSinteticos.excel();
        long original = recibido(liquidacion("LIQUIDADOS_A.XLS", contenido));
        int archivosAntes = contarArchivos();

        ResultadoRecepcion otraVez = ingesta.recibir(manual("otro-nombre.xls", contenido, TipoInsumo.LIQUIDACION));

        assertThat(otraVez).isInstanceOfSatisfying(ResultadoRecepcion.Duplicado.class, duplicado -> {
            assertThat(duplicado.originalId()).isEqualTo(original);
            assertThat(duplicado.recibidoAt()).isNotNull();
        });
        assertThat(contarArchivos()).isEqualTo(archivosAntes);
        assertThat(auditorias("ARCHIVO_DUPLICADO", original)).isOne();
    }

    @Test
    @DisplayName("CP-002-04-1 Si la copia no puede guardarse, el archivo no se registra ni se procesa")
    void copiaQueNoSeGuarda() {
        almacenQuePuedeFallar.fallar.set(true);
        int archivosAntes = contarArchivos();

        ResultadoRecepcion resultado = ingesta.recibir(liquidacion("LIQUIDADOS_A.XLS", ArchivosSinteticos.excel()));

        assertThat(resultado).isInstanceOf(ResultadoRecepcion.NoGuardado.class);
        assertThat(contarArchivos()).isEqualTo(archivosAntes);
    }

    @Test
    @DisplayName("CP-003-01-1 Un archivo cargado a mano se valida igual que uno automático, con el mismo pack")
    void cargaManualComoAutomatica() {
        long automatico = recibido(liquidacion("LIQUIDADOS_A.XLS", ArchivosSinteticos.liquidacion()));
        long manual = recibido(manual("LIQUIDADOS_A.XLS", ArchivosSinteticos.liquidacion(), TipoInsumo.LIQUIDACION));

        assertThat(ingesta.validar(automatico)).isEqualTo(EstadoArchivo.VALIDADO);
        assertThat(ingesta.validar(manual)).isEqualTo(EstadoArchivo.VALIDADO);

        long packDeDiners = packs.packDe(DINERS).orElseThrow().bankPackId();
        assertThat(fila(automatico).get("bank_pack_id")).isEqualTo(packDeDiners);
        assertThat(fila(manual).get("bank_pack_id")).isEqualTo(packDeDiners);
        assertThat(auditorias("ARCHIVO_VALIDADO", manual)).isOne();
    }

    @Test
    @DisplayName("CP-003-02-1 Un archivo cargado a mano registra quién lo cargó y cuándo")
    void quienLoCargo() {
        long analista = analista();

        long id = recibido(new EntradaArchivo(
                "liquidacion.xls",
                OrigenArchivo.CARGA_MANUAL,
                TipoInsumo.LIQUIDACION,
                DINERS,
                analista,
                new ByteArrayInputStream(ArchivosSinteticos.excel())));

        Map<String, Object> fila = fila(id);
        assertThat(fila.get("origen")).isEqualTo("CARGA_MANUAL");
        assertThat(fila.get("created_by")).isEqualTo(analista);
        assertThat(fila.get("recibido_at")).isNotNull();
        assertThat(jdbc.queryForObject(
                        "SELECT usuario_id FROM auditoria WHERE accion = 'ARCHIVO_INGESTADO' AND registro_id = ?",
                        Long.class,
                        id))
                .isEqualTo(analista);
    }

    @Test
    @DisplayName("CP-003-03-1 Un archivo que no es del tipo indicado se rechaza con su motivo")
    void tipoQueNoCorresponde() {
        long id = recibido(manual(
                "LIQUIDADOS_A.XLS", "fecha;lote;valor\n".getBytes(StandardCharsets.UTF_8), TipoInsumo.LIQUIDACION));

        assertThat(ingesta.validar(id)).isEqualTo(EstadoArchivo.RECHAZADO);

        assertThat(fila(id).get("error_detalle").toString()).contains("no es un Excel ni un ZIP");
        assertThat(fila(id).get("bank_pack_id")).isNull();
        assertThat(auditorias("ARCHIVO_RECHAZADO", id)).isOne();
    }

    @Test
    @DisplayName("CP-SEC053-1 Un archivo disfrazado de Excel se rechaza por su contenido, diga lo que diga su nombre")
    void tipoDisfrazado() {
        byte[] pdf = "%PDF-1.7 sintético".getBytes(StandardCharsets.UTF_8);

        long id = recibido(liquidacion("LIQUIDADOS_A.XLS", pdf));

        assertThat(ingesta.validar(id)).isEqualTo(EstadoArchivo.RECHAZADO);
        assertThat(fila(id).get("error_detalle").toString()).contains("SEC-053");
    }

    @Test
    @DisplayName("CP-SEC050-1 Un archivo que supera el tamaño máximo no se guarda ni se registra, y queda auditado")
    void demasiadoGrande() {
        int archivosAntes = contarArchivos();
        int auditoriasAntes = auditoriasSinObjeto("ARCHIVO_DEMASIADO_GRANDE");

        ResultadoRecepcion resultado = ingesta.recibir(liquidacion(
                "LIQUIDADOS_A.XLS", ArchivosSinteticos.azar((int) ConfiguracionDePrueba.TAMANO_MAXIMO + 1)));

        assertThat(resultado).isEqualTo(new ResultadoRecepcion.DemasiadoGrande(ConfiguracionDePrueba.TAMANO_MAXIMO));
        assertThat(contarArchivos()).isEqualTo(archivosAntes);
        assertThat(auditoriasSinObjeto("ARCHIVO_DEMASIADO_GRANDE")).isEqualTo(auditoriasAntes + 1);
    }

    @Test
    @DisplayName("CP-SEC051-1 El nombre con que llega un archivo es solo un dato: sin ruta, y el almacén va por huella")
    void nombreQueEsUnaRuta() {
        byte[] contenido = ArchivosSinteticos.excel();

        long id = recibido(liquidacion("../../etc/LIQUIDADOS_A.XLS\u0000", contenido));

        Map<String, Object> fila = fila(id);
        assertThat(fila.get("nombre_original")).isEqualTo("LIQUIDADOS_A.XLS");
        String huella = sha256(contenido);
        assertThat(fila.get("ruta_almacen"))
                .isEqualTo(huella.substring(0, 2) + "/" + huella.substring(2, 4) + "/" + huella);
    }

    @Test
    @DisplayName("CP-015-02-1 Un ZIP con los Excel y sus copias en texto: cada Excel queda como archivo hijo validado")
    void zipConExcelYTexto() {
        Map<String, byte[]> miembros = new LinkedHashMap<>();
        for (String grupo : List.of("A", "B", "C")) {
            miembros.put("LIQUIDADOS_" + grupo + ".XLS", ArchivosSinteticos.liquidacion());
            miembros.put("LIQUIDADOS_" + grupo + ".TXT", ArchivosSinteticos.azar(512));
        }
        long zip = recibido(liquidacion("entrega.zip", ArchivosSinteticos.zip(miembros)));

        assertThat(ingesta.validar(zip)).isEqualTo(EstadoArchivo.VALIDADO);

        List<Map<String, Object>> hijos = jdbc.queryForList(
                "SELECT nombre_original, estado, hash_sha256, bank_pack_id FROM archivos_ingestados"
                        + " WHERE archivo_padre_id = ? ORDER BY nombre_original",
                zip);
        assertThat(hijos)
                .extracting(hijo -> hijo.get("nombre_original"), hijo -> hijo.get("estado"))
                .containsExactly(
                        tuple("LIQUIDADOS_A.XLS", "VALIDADO"),
                        tuple("LIQUIDADOS_B.XLS", "VALIDADO"),
                        tuple("LIQUIDADOS_C.XLS", "VALIDADO"));
        assertThat(hijos.getFirst().get("hash_sha256")).isEqualTo(sha256(miembros.get("LIQUIDADOS_A.XLS")));
        String metadatos = fila(zip).get("metadatos").toString();
        assertThat(metadatos).contains("LIQUIDADOS_A.TXT").contains("COPIA_EN_TEXTO");
        assertThat(fila(zip).get("bank_pack_id")).isNotNull();
    }

    @Test
    @DisplayName("CP-015-02-7 Un ZIP con sus archivos en una carpeta de la raíz, como llega del SFTP, se valida igual")
    void zipConCarpetaEnLaRaiz() {
        Map<String, byte[]> miembros = new LinkedHashMap<>();
        miembros.put("ENTREGA_SEMANAL/", new byte[0]);
        miembros.put("ENTREGA_SEMANAL/LIQUIDADOS_A.XLS", ArchivosSinteticos.liquidacion());
        miembros.put("ENTREGA_SEMANAL/LIQUIDADOS_A.TXT", ArchivosSinteticos.azar(512));
        long zip = recibido(liquidacion("entrega.zip", ArchivosSinteticos.zip(miembros)));

        assertThat(ingesta.validar(zip)).isEqualTo(EstadoArchivo.VALIDADO);

        assertThat(jdbc.queryForList(
                        "SELECT nombre_original FROM archivos_ingestados WHERE archivo_padre_id = ?",
                        String.class,
                        zip))
                .containsExactly("LIQUIDADOS_A.XLS");
        assertThat(jdbc.queryForObject(
                        "SELECT metadatos->>'carpeta' FROM archivos_ingestados WHERE id = ?", String.class, zip))
                .isEqualTo("ENTREGA_SEMANAL");
    }

    @Test
    @DisplayName("CP-015-02-10 En la entrega de Diners, DI se anota como deshabilitado con su motivo y solo se carga DC"
            + " (AP-253)")
    void zipConDiDeshabilitado() {
        Map<String, byte[]> miembros = new LinkedHashMap<>();
        miembros.put("LIQUIDADOS_DC.XLS", ArchivosSinteticos.liquidacion());
        miembros.put("LIQUIDADOS_DC.TXT", ArchivosSinteticos.azar(512));
        miembros.put("LIQUIDADOS_DI.XLS", ArchivosSinteticos.liquidacion());
        miembros.put("LIQUIDADOS_DI.TXT", ArchivosSinteticos.azar(512));
        long zip = recibido(liquidacion("entrega.zip", ArchivosSinteticos.zip(miembros)));

        assertThat(ingesta.validar(zip)).isEqualTo(EstadoArchivo.VALIDADO);

        assertThat(jdbc.queryForList(
                        "SELECT nombre_original FROM archivos_ingestados WHERE archivo_padre_id = ?",
                        String.class,
                        zip))
                .containsExactly("LIQUIDADOS_DC.XLS");
        assertThat(jdbc.queryForObject(
                        "SELECT m->>'estado' || ' | ' || (m->>'motivo') FROM archivos_ingestados a,"
                                + " jsonb_array_elements(a.metadatos->'miembros') m"
                                + " WHERE a.id = ? AND m->>'nombre' = 'LIQUIDADOS_DI.XLS'",
                        String.class,
                        zip))
                .startsWith("DESHABILITADO | ")
                .contains("DC ya trae los vales de Discover");
    }

    @Test
    @DisplayName("CP-015-02-11 Un DI de Diners subido suelto se rechaza con el motivo del pack (AP-253)")
    void diSueltoDeshabilitado() {
        long id = recibido(liquidacion("LIQUIDADOS_DI.XLS", ArchivosSinteticos.liquidacion()));

        assertThat(ingesta.validar(id)).isEqualTo(EstadoArchivo.RECHAZADO);
        assertThat(fila(id).get("error_detalle").toString())
                .contains("deshabilitado")
                .contains("DC ya trae los vales de Discover");
    }

    @Test
    @DisplayName("CP-002-03-2 Un Excel del ZIP que ya se había recibido no se registra otra vez")
    void zipConUnExcelRepetido() {
        byte[] yaRecibido = ArchivosSinteticos.liquidacion();
        long original = recibido(liquidacion("LIQUIDADOS_A.XLS", yaRecibido));
        long zip = recibido(liquidacion(
                "entrega.zip",
                ArchivosSinteticos.zip(
                        Map.of("LIQUIDADOS_A.XLS", yaRecibido, "LIQUIDADOS_B.XLS", ArchivosSinteticos.liquidacion()))));

        assertThat(ingesta.validar(zip)).isEqualTo(EstadoArchivo.VALIDADO);

        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM archivos_ingestados WHERE archivo_padre_id = ?", Integer.class, zip))
                .isOne();
        assertThat(fila(zip).get("metadatos").toString()).contains("REPETIDO");
        assertThat(auditorias("ARCHIVO_DUPLICADO", original)).isOne();
    }

    @Test
    @DisplayName("CP-SEC053-2 Un ZIP cuyo único Excel está disfrazado se rechaza, y el disfrazado también")
    void zipConExcelDisfrazado() {
        long zip = recibido(liquidacion(
                "entrega.zip",
                ArchivosSinteticos.zip(
                        Map.of("LIQUIDADOS_A.XLS", "no soy un Excel".getBytes(StandardCharsets.UTF_8)))));

        assertThat(ingesta.validar(zip)).isEqualTo(EstadoArchivo.RECHAZADO);

        assertThat(jdbc.queryForObject(
                        "SELECT estado FROM archivos_ingestados WHERE archivo_padre_id = ?", String.class, zip))
                .isEqualTo("RECHAZADO");
        assertThat(fila(zip).get("error_detalle").toString()).contains("ningún Excel de liquidación válido");
    }

    @Test
    @DisplayName("CP-SEC050-2 Un ZIP con más miembros que el máximo se rechaza, y ninguno queda registrado")
    void zipConDemasiadosMiembros() {
        Map<String, byte[]> miembros = new LinkedHashMap<>();
        for (int i = 0; i <= ConfiguracionDePrueba.MIEMBROS_MAXIMOS; i++) {
            miembros.put("LIQUIDADOS_" + i + ".XLS", ArchivosSinteticos.excel());
        }
        long zip = recibido(liquidacion("entrega.zip", ArchivosSinteticos.zip(miembros)));

        assertThat(ingesta.validar(zip)).isEqualTo(EstadoArchivo.RECHAZADO);

        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM archivos_ingestados WHERE archivo_padre_id = ?", Integer.class, zip))
                .isZero();
        assertThat(fila(zip).get("error_detalle").toString())
                .contains("más de " + ConfiguracionDePrueba.MIEMBROS_MAXIMOS);
    }

    @Test
    @DisplayName("HU-060 Un archivo de un liquidador sin pack habilitado se rechaza con su motivo")
    void liquidadorSinPack() {
        long id = recibido(new EntradaArchivo(
                "liquidacion.xls",
                OrigenArchivo.CARGA_MANUAL,
                TipoInsumo.LIQUIDACION,
                SIN_PACK,
                usuarios.idDelSistema(),
                new ByteArrayInputStream(ArchivosSinteticos.excel())));

        assertThat(ingesta.validar(id)).isEqualTo(EstadoArchivo.RECHAZADO);
        assertThat(fila(id).get("error_detalle").toString()).contains("no tiene un pack habilitado");
    }

    @Test
    @DisplayName("HU-003 Un archivo de un banco que no está en el catálogo no se recibe")
    void bancoDesconocido() {
        ResultadoRecepcion resultado = ingesta.recibir(new EntradaArchivo(
                "liquidacion.xls",
                OrigenArchivo.CARGA_MANUAL,
                TipoInsumo.LIQUIDACION,
                "no-existe",
                usuarios.idDelSistema(),
                new ByteArrayInputStream(ArchivosSinteticos.excel())));

        assertThat(resultado).isInstanceOf(ResultadoRecepcion.NoRecibido.class);
    }

    @Test
    @DisplayName("EST-01 Un archivo ya validado no se vuelve a validar")
    void validarDosVeces() {
        long id = recibido(liquidacion("LIQUIDADOS_A.XLS", ArchivosSinteticos.liquidacion()));
        assertThat(ingesta.validar(id)).isEqualTo(EstadoArchivo.VALIDADO);

        assertThatThrownBy(() -> ingesta.validar(id)).isInstanceOf(TransicionInvalida.class);
    }

    @Test
    @DisplayName("DEC-058 p. 4 El reporte de BC se valida con el pack común, sin banco")
    void reporteDeBcConPackComun() {
        long id = recibido(reporteBc(ArchivosSinteticos.reporteBc()));

        assertThat(ingesta.validar(id)).isEqualTo(EstadoArchivo.VALIDADO);
        assertThat(fila(id).get("banco_id")).isNull();
        assertThat(fila(id).get("bank_pack_id"))
                .isEqualTo(packs.comun().orElseThrow().bankPackId());
    }

    @Test
    @DisplayName("TSK-040 La entrega sintética de Diners se valida, con sus tres Excel como archivos hijos")
    void entregaSinteticaDeDiners(@TempDir Path salida) throws IOException {
        GeneradorDeSinteticos.Resultado sinteticos = GeneradorDeSinteticos.generar(
                Path.of(ConfiguracionDePrueba.RUTA_PACKS), salida, LocalDate.of(2026, 11, 24), SEMILLA_PROPIA);
        long zip = recibido(
                liquidacion(sinteticos.entrega().getFileName().toString(), Files.readAllBytes(sinteticos.entrega())));

        assertThat(ingesta.validar(zip)).isEqualTo(EstadoArchivo.VALIDADO);

        assertThat(jdbc.queryForList(
                        "SELECT estado FROM archivos_ingestados WHERE archivo_padre_id = ? ORDER BY nombre_original",
                        String.class,
                        zip))
                .containsExactly("VALIDADO", "VALIDADO", "VALIDADO");
    }

    @Test
    @DisplayName(
            "AP-188 Al validar una liquidación se le asegura el corte de miércoles a martes de su vale más reciente")
    void corteAlValidar() {
        long uno = recibido(liquidacion("LIQUIDADOS_A.XLS", ArchivosSinteticos.liquidacion()));
        long otro = recibido(liquidacion("LIQUIDADOS_B.XLS", ArchivosSinteticos.liquidacion()));

        assertThat(ingesta.validar(uno)).isEqualTo(EstadoArchivo.VALIDADO);
        assertThat(ingesta.validar(otro)).isEqualTo(EstadoArchivo.VALIDADO);

        Map<String, Object> corte = jdbc.queryForMap(
                "SELECT c.id, c.fecha_desde::text AS desde, c.fecha_hasta::text AS hasta, c.estado FROM cortes c"
                        + " JOIN archivos_ingestados a ON a.id = ? AND (a.metadatos->>'corte_id')::bigint = c.id",
                uno);
        assertThat(corte.get("desde")).isEqualTo("2026-11-18");
        assertThat(corte.get("hasta")).isEqualTo(ArchivosSinteticos.CORTE.toString());
        assertThat(corte.get("estado")).isEqualTo("ABIERTO");
        assertThat(jdbc.queryForObject(
                        "SELECT (metadatos->>'corte_id')::bigint FROM archivos_ingestados WHERE id = ?",
                        Long.class,
                        otro))
                .as("la misma semana, el mismo corte")
                .isEqualTo(corte.get("id"));
        assertThat(jdbc.queryForObject(
                        "SELECT (metadatos->'registros'->>'leidos')::int FROM archivos_ingestados WHERE id = ?",
                        Integer.class,
                        uno))
                .isPositive();
    }

    @Test
    @DisplayName(
            "CP-015-03-3 Un archivo con la firma de Excel que no se puede leer con su layout se rechaza con el motivo")
    void excelQueNoSeLee() {
        long id = recibido(liquidacion("LIQUIDADOS_A.XLS", ArchivosSinteticos.excel()));

        assertThat(ingesta.validar(id)).isEqualTo(EstadoArchivo.RECHAZADO);
        assertThat(fila(id).get("error_detalle").toString()).contains("No es un Excel 97-2003 que se pueda leer");
    }

    @Test
    @DisplayName(
            "CP-SEC053-6 Un ZIP que no es un libro de Excel, subido como reporte del ERP, se rechaza sin expandirlo")
    void zipComoReporte() throws IOException {
        ByteArrayOutputStream zip = new ByteArrayOutputStream();
        try (ZipOutputStream salida = new ZipOutputStream(zip)) {
            salida.putNextEntry(new ZipEntry("reporte.csv"));
            salida.write("lote;voucher\n".getBytes(StandardCharsets.UTF_8));
            salida.closeEntry();
        }
        long id = recibido(reporteBc(zip.toByteArray()));

        assertThat(ingesta.validar(id)).isEqualTo(EstadoArchivo.RECHAZADO);
        assertThat(fila(id).get("error_detalle").toString()).contains("No es un Excel 2007 o posterior");
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM archivos_ingestados WHERE archivo_padre_id = ?", Integer.class, id))
                .isZero();
    }

    @Test
    @DisplayName("CP-016-03-2 En la entrega descuadrada se rechazan los Excel con un bloque descuadrado, con el motivo")
    void entregaDescuadrada(@TempDir Path salida) throws IOException {
        GeneradorDeSinteticos.Resultado sinteticos = GeneradorDeSinteticos.generar(
                Path.of(ConfiguracionDePrueba.RUTA_PACKS),
                salida,
                ArchivosSinteticos.CORTE,
                ArchivosSinteticos.nuevaSemilla());
        long zip = recibido(liquidacion("entrega.zip", Files.readAllBytes(sinteticos.variante())));

        assertThat(ingesta.validar(zip)).isEqualTo(EstadoArchivo.VALIDADO);

        Map<String, String> estados = new LinkedHashMap<>();
        Map<String, String> motivos = new LinkedHashMap<>();
        jdbc.query(
                "SELECT nombre_original, estado, coalesce(error_detalle, '') AS motivo FROM archivos_ingestados"
                        + " WHERE archivo_padre_id = ?",
                fila -> {
                    estados.put(fila.getString("nombre_original"), fila.getString("estado"));
                    motivos.put(fila.getString("nombre_original"), fila.getString("motivo"));
                },
                zip);
        assertThat(estados)
                .containsEntry("LIQUIDADOS_DC.XLS", "RECHAZADO")
                .containsEntry("LIQUIDADOS_ID.XLS", "VALIDADO")
                .containsEntry("LIQUIDADOS_IDMC.XLS", "RECHAZADO");
        assertThat(motivos.get("LIQUIDADOS_DC.XLS")).contains("no cuadra").contains("«valor total»");
    }

    @Test
    @DisplayName(
            "CP-016-03-3 Un vale con un importe que no es un número descuadra su bloque: el archivo se rechaza y la"
                    + " fila queda guardada con su motivo (AP-541)")
    void rechazadoConFilaIlegible() {
        long id = recibido(liquidacion(
                "ARCHIVO_A.XLS",
                ArchivosSinteticos.liquidacion(hoja -> primerVale(hoja)
                        .getCell(ArchivosSinteticos.columna(hoja, "EUT7VL"))
                        .setCellValue("DIEZ"))));

        assertThat(ingesta.validar(id)).isEqualTo(EstadoArchivo.RECHAZADO);

        assertThat(fila(id).get("error_detalle").toString())
                .contains("no cuadra")
                .contains("diferencia");
        assertThat(filasGuardadas(id))
                .singleElement()
                .satisfies(motivo -> assertThat(motivo).contains("valor total"));
        FilasObservadasQueryService.FilasObservadas filas =
                filasObservadas.deArchivo(id).orElseThrow();
        assertThat(filas.total()).isOne();
        assertThat(filas.filas().getFirst().contenido())
                .as("la fila tal como llegó, leída del original aunque el archivo se rechazara, y sin datos personales")
                .contains(new FilasObservadasQueryService.Columna("EUT7VL", "DIEZ"))
                .extracting(FilasObservadasQueryService.Columna::columna)
                .doesNotContain("EUFKXT");
    }

    @Test
    @DisplayName("CP-SEC052-4 Un archivo con varias fórmulas se rechaza y las guarda todas, con su fila (AP-541)")
    void rechazadoConVariasFormulas() {
        long id = recibido(liquidacion("ARCHIVO_A.XLS", ArchivosSinteticos.liquidacion(hoja -> {
            hoja.getRow(2).createCell(1).setCellFormula("1+1");
            hoja.getRow(3).createCell(1).setCellFormula("1+1");
        })));

        assertThat(ingesta.validar(id)).isEqualTo(EstadoArchivo.RECHAZADO);

        assertThat(fila(id).get("error_detalle").toString()).contains("Hay 2 celdas");
        assertThat(filasGuardadas(id))
                .hasSize(2)
                .allSatisfy(motivo -> assertThat(motivo).contains("órmula"));
    }

    @Test
    @DisplayName("AP-541 Un vale con la fecha ilegible, o sin fecha, rechaza la liquidación y dice en qué fila está")
    void valesSinFecha() {
        int[] linea = new int[1];
        long ilegible = recibido(liquidacion("ARCHIVO_A.XLS", ArchivosSinteticos.liquidacion(hoja -> {
            Row vale = primerVale(hoja);
            linea[0] = vale.getRowNum() + 1;
            vale.getCell(ArchivosSinteticos.columna(hoja, "EUOENU")).setCellValue(20261340);
        })));
        long vacia = recibido(liquidacion(
                "ARCHIVO_B.XLS",
                ArchivosSinteticos.liquidacion(hoja -> primerVale(hoja)
                        .getCell(ArchivosSinteticos.columna(hoja, "EUOENU"))
                        .setBlank())));

        assertThat(ingesta.validar(ilegible)).isEqualTo(EstadoArchivo.RECHAZADO);
        assertThat(ingesta.validar(vacia)).isEqualTo(EstadoArchivo.RECHAZADO);

        assertThat(fila(ilegible).get("error_detalle").toString())
                .startsWith("Hay un vale que no se puede leer, en la fila " + linea[0] + ": fecha del vale");
        assertThat(fila(vacia).get("error_detalle").toString()).contains("fecha del vale es obligatorio y viene vacío");
        assertThat(filasGuardadas(vacia)).hasSize(1);
    }

    @Test
    @DisplayName("AP-541 En un ZIP, el Excel con un vale que no se puede leer se rechaza y los demás se aceptan")
    void zipConUnValeSinLeer() {
        Map<String, byte[]> entrega = new LinkedHashMap<>(ArchivosSinteticos.entregaDeLiquidacion());
        String malo = entrega.keySet().iterator().next();
        entrega.computeIfPresent(
                malo,
                (nombre, excel) -> ArchivosSinteticos.conCambio(
                        excel,
                        hoja -> primerVale(hoja)
                                .getCell(ArchivosSinteticos.columna(hoja, "EUOENU"))
                                .setBlank()));
        long zip = recibido(liquidacion("entrega.zip", ArchivosSinteticos.zip(entrega)));

        assertThat(ingesta.validar(zip)).isEqualTo(EstadoArchivo.VALIDADO);

        Map<String, String> estados = new LinkedHashMap<>();
        jdbc.query(
                "SELECT nombre_original, estado FROM archivos_ingestados WHERE archivo_padre_id = ?",
                fila -> {
                    estados.put(fila.getString("nombre_original"), fila.getString("estado"));
                },
                zip);
        assertThat(estados).hasSizeGreaterThan(1).containsEntry(malo, "RECHAZADO");
        estados.remove(malo);
        assertThat(estados.values()).containsOnly("VALIDADO");
    }

    private static Row primerVale(Sheet hoja) {
        int tipo = ArchivosSinteticos.columna(hoja, "EUN5NU");
        for (int i = 1; i <= hoja.getLastRowNum(); i++) {
            if ("2".equals(new DataFormatter().formatCellValue(hoja.getRow(i).getCell(tipo)))) {
                return hoja.getRow(i);
            }
        }
        throw new AssertionError("El archivo sintético no trae ningún vale");
    }

    /** Los motivos de las filas observadas de un archivo, en su orden. */
    private List<String> filasGuardadas(long id) {
        return jdbc.queryForList(
                "SELECT o->>'motivo' FROM archivos_ingestados a,"
                        + " jsonb_array_elements(a.metadatos->'registros'->'observadas') o WHERE a.id = ?",
                String.class,
                id);
    }

    private long recibido(EntradaArchivo entrada) {
        ResultadoRecepcion resultado = ingesta.recibir(entrada);
        assertThat(resultado).isInstanceOf(ResultadoRecepcion.Recibido.class);
        return ((ResultadoRecepcion.Recibido) resultado).archivoId();
    }

    private EntradaArchivo liquidacion(String nombre, byte[] contenido) {
        return new EntradaArchivo(
                nombre,
                OrigenArchivo.SFTP,
                TipoInsumo.LIQUIDACION,
                DINERS,
                usuarios.idDelSistema(),
                new ByteArrayInputStream(contenido));
    }

    private EntradaArchivo manual(String nombre, byte[] contenido, TipoInsumo tipo) {
        return new EntradaArchivo(
                nombre,
                OrigenArchivo.CARGA_MANUAL,
                tipo,
                tipo.usaPackComun() ? null : DINERS,
                usuarios.idDelSistema(),
                new ByteArrayInputStream(contenido));
    }

    private EntradaArchivo reporteBc(byte[] contenido) {
        return manual("reporte-bc-sintetico.xlsx", contenido, TipoInsumo.PARTIDAS_ABIERTAS_ERP);
    }

    /** Un analista sintético, con un correo de un dominio reservado que no existe. */
    private long analista() {
        jdbc.update("INSERT INTO usuarios (email, nombre, rol) VALUES ('analista@prueba.invalid', 'Analista de prueba',"
                + " 'ANALISTA') ON CONFLICT (email) DO NOTHING");
        return jdbc.queryForObject("SELECT id FROM usuarios WHERE email = 'analista@prueba.invalid'", Long.class);
    }

    private Map<String, Object> fila(long id) {
        return jdbc.queryForMap("SELECT * FROM archivos_ingestados WHERE id = ?", id);
    }

    private int contarArchivos() {
        return jdbc.queryForObject("SELECT count(*) FROM archivos_ingestados", Integer.class);
    }

    private int auditorias(String accion, long registroId) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM auditoria WHERE accion = ? AND tabla = 'archivos_ingestados' AND registro_id = ?",
                Integer.class,
                accion,
                registroId);
    }

    private int auditoriasSinObjeto(String accion) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM auditoria WHERE accion = ? AND tabla IS NULL AND registro_id IS NULL",
                Integer.class,
                accion);
    }

    private static String sha256(byte[] contenido) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(contenido));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * La carga del reporte de BC (HU-011 a HU-013; FLN-04; TRX-12; AP-190) con el reporte sintético del generador: 20
     * partidas, de las que una es de "clientes generales" y otra de otro banco (TSK-040).
     */
    @Nested
    @DisplayName("Carga del reporte de BC (HU-011, HU-012, HU-013)")
    class CargaDelReporteDeBc {

        /** Las partidas del reporte sintético que se cargan: las 20 menos la de "clientes generales". */
        private static final int PARTIDAS_CARGADAS = 19;

        private long validado(byte[] contenido) {
            long id = recibido(reporteBc(contenido));
            assertThat(ingesta.validar(id)).isEqualTo(EstadoArchivo.VALIDADO);
            return id;
        }

        private int partidas(long archivoId, String condicion) {
            return jdbc.queryForObject(
                    "SELECT count(*) FROM partidas_abiertas_erp WHERE archivo_id = ? AND " + condicion,
                    Integer.class,
                    archivoId);
        }

        private String metadato(long archivoId, String ruta) {
            return jdbc.queryForObject(
                    "SELECT metadatos #>> CAST(? AS text[]) FROM archivos_ingestados WHERE id = ?",
                    String.class,
                    "{" + ruta + "}",
                    archivoId);
        }

        @Test
        @DisplayName("CP-011-01-2 Las partidas de todos los bancos quedan cargadas y vigentes, y el archivo PROCESADO")
        void cargaVigente() {
            long id = validado(ArchivosSinteticos.reporteBc());

            assertThat(ingesta.cargarReporteErp(id)).isEqualTo(EstadoArchivo.PROCESADO);

            Map<String, Object> archivo = fila(id);
            assertThat(archivo.get("estado")).isEqualTo("PROCESADO");
            assertThat(archivo.get("total_registros")).isEqualTo(PARTIDAS_CARGADAS);
            assertThat(archivo.get("procesado_at")).isNotNull();
            assertThat(partidas(id, "vigente AND banco_id IS NULL")).isEqualTo(PARTIDAS_CARGADAS);
            assertThat(jdbc.queryForObject(
                            "SELECT sum(valor) = (SELECT total_monto FROM archivos_ingestados WHERE id = ?)"
                                    + " FROM partidas_abiertas_erp WHERE archivo_id = ?",
                            Boolean.class,
                            id,
                            id))
                    .isTrue();
            assertThat(jdbc.queryForObject(
                            "SELECT count(DISTINCT cuenta_ruc_liquidador) FROM partidas_abiertas_erp WHERE archivo_id = ?",
                            Integer.class,
                            id))
                    .as("también las del otro banco: el cruce es contra todos (RB-17)")
                    .isEqualTo(2);
            assertThat(partidas(id, "marca IS NULL"))
                    .as("la marca registrada en caja no se lee: no es llave (DIN-19; AP-260)")
                    .isEqualTo(PARTIDAS_CARGADAS);
            assertThat(auditorias("REPORTE_ERP_CARGADO", id)).isOne();
        }

        @Test
        @DisplayName(
                "CP-013-01-2 Ninguna partida de \"clientes generales\" se carga, y se informa cuántas (CP-013-02-2)")
        void perfilExcluido() {
            long id = validado(ArchivosSinteticos.reporteBc());

            ingesta.cargarReporteErp(id);

            assertThat(partidas(id, "perfil_contable = 'clientes generales'")).isZero();
            assertThat(metadato(id, "registros,excluidos,perfiles-excluidos")).isEqualTo("1");
            assertThat(jdbc.queryForObject(
                            "SELECT contexto->>'excluidas' FROM auditoria WHERE accion = 'REPORTE_ERP_CARGADO'"
                                    + " AND registro_id = ?",
                            String.class,
                            id))
                    .isEqualTo("1");
        }

        @Test
        @DisplayName(
                "DEC-006 §3 Cada partida lleva su identidad PROVISIONAL-1, con las llaves sin ceros a la izquierda")
        void identidadYLlaves() {
            long id = validado(ArchivosSinteticos.reporteBc());

            ingesta.cargarReporteErp(id);

            Map<String, Object> conCeros = jdbc.queryForMap(
                    "SELECT voucher, lote, valores_originales->>'voucher' AS voucher_original,"
                            + " valores_originales->>'lote' AS lote_original FROM partidas_abiertas_erp"
                            + " WHERE archivo_id = ? AND valores_originales->>'voucher' LIKE '00%'",
                    id);
            assertThat(conCeros.get("voucher_original")).isEqualTo("00" + conCeros.get("voucher"));
            assertThat(conCeros.get("lote_original")).isEqualTo("00" + conCeros.get("lote"));
            jdbc.query(
                    "SELECT lote, voucher, autorizacion, asiento_erp, valor, identidad_hash, identidad_regla"
                            + " FROM partidas_abiertas_erp WHERE archivo_id = ?",
                    fila -> {
                        assertThat(fila.getString("identidad_regla")).isEqualTo(IdentidadDePartida.REGLA);
                        assertThat(fila.getString("identidad_hash"))
                                .isEqualTo(IdentidadDePartida.huella(
                                        fila.getString("lote"),
                                        fila.getString("voucher"),
                                        fila.getString("autorizacion"),
                                        fila.getString("asiento_erp"),
                                        Money.exacto(fila.getBigDecimal("valor"))));
                    },
                    id);
            assertThat(partidas(id, "identidad_unica")).isEqualTo(PARTIDAS_CARGADAS);
        }

        @Test
        @DisplayName("CP-012-01-2 Una partida sin un campo obligatorio no se carga y queda con su línea y el campo")
        void partidasObservadas() {
            long id = validado(ArchivosSinteticos.reporteBc(hoja -> {
                hoja.getRow(1)
                        .getCell(ArchivosSinteticos.columna(hoja, "Num. Lote"))
                        .setBlank();
                hoja.getRow(2)
                        .getCell(ArchivosSinteticos.columna(hoja, "Perfil de asiento contable"))
                        .setBlank();
                hoja.getRow(3)
                        .getCell(ArchivosSinteticos.columna(hoja, "Fecha de vencimiento"))
                        .setCellValue("FECHA-INVENTADA");
            }));

            assertThat(ingesta.cargarReporteErp(id)).isEqualTo(EstadoArchivo.PROCESADO);

            assertThat(partidas(id, "true")).isEqualTo(PARTIDAS_CARGADAS - 3);
            assertThat(jdbc.queryForList(
                            "SELECT (o->>'linea') || ': ' || (o->>'motivo') FROM archivos_ingestados a,"
                                    + " jsonb_array_elements(a.metadatos->'registros'->'observadas') o WHERE a.id = ?",
                            String.class,
                            id))
                    .satisfiesExactly(
                            linea -> assertThat(linea).startsWith("2: ").contains("lote es obligatorio"),
                            linea -> assertThat(linea).startsWith("3: ").contains("perfil es obligatorio"),
                            linea -> assertThat(linea).startsWith("4: ").contains("fecha_registro"));
        }

        @Test
        @DisplayName("DEC-006 p. 2 Si una identidad se repite en la carga, ninguna de esas partidas entra en el cruce")
        void identidadRepetida() {
            long id = validado(ArchivosSinteticos.reporteBc(hoja -> {
                Row copia = hoja.createRow(hoja.getLastRowNum() + 1);
                hoja.getRow(1).forEach(celda -> {
                    if (celda.getCellType() == CellType.NUMERIC) {
                        copia.createCell(celda.getColumnIndex()).setCellValue(celda.getNumericCellValue());
                    } else {
                        copia.createCell(celda.getColumnIndex()).setCellValue(celda.getStringCellValue());
                    }
                });
            }));

            ingesta.cargarReporteErp(id);

            assertThat(partidas(id, "NOT identidad_unica")).isEqualTo(2);
            assertThat(metadato(id, "carga,no_unicas")).isEqualTo("2");
        }

        @Test
        @DisplayName("CA-011-01 Una carga nueva retira la anterior: solo hay una carga vigente")
        void cargaNuevaRetiraLaAnterior() {
            long anterior = validado(ArchivosSinteticos.reporteBc());
            ingesta.cargarReporteErp(anterior);
            long nueva = validado(ArchivosSinteticos.reporteBc());

            ingesta.cargarReporteErp(nueva);

            assertThat(partidas(anterior, "vigente")).isZero();
            assertThat(partidas(nueva, "vigente")).isEqualTo(PARTIDAS_CARGADAS);
            assertThat(jdbc.queryForObject(
                            "SELECT count(DISTINCT archivo_id) FROM partidas_abiertas_erp WHERE vigente",
                            Integer.class))
                    .isOne();
            assertThat(Integer.parseInt(metadato(nueva, "carga,retiradas"))).isGreaterThanOrEqualTo(PARTIDAS_CARGADAS);
        }

        @Test
        @DisplayName("TRX-12 Si la carga falla, el archivo queda ERROR_PROCESO y se puede reintentar sin duplicar")
        void reintento() {
            long id = validado(ArchivosSinteticos.reporteBc());
            almacenQuePuedeFallar.fallarAlAbrir.set(true);

            assertThat(ingesta.cargarReporteErp(id)).isEqualTo(EstadoArchivo.ERROR_PROCESO);

            assertThat(fila(id).get("estado")).isEqualTo("ERROR_PROCESO");
            assertThat((String) fila(id).get("error_detalle")).contains("puede reintentarse");
            assertThat(partidas(id, "true")).isZero();
            almacenQuePuedeFallar.fallarAlAbrir.set(false);

            assertThat(ingesta.cargarReporteErp(id)).isEqualTo(EstadoArchivo.PROCESADO);

            assertThat(partidas(id, "vigente")).isEqualTo(PARTIDAS_CARGADAS);
            assertThatThrownBy(() -> ingesta.cargarReporteErp(id))
                    .as("una carga ya PROCESADO no se vuelve a cargar")
                    .isInstanceOf(TransicionInvalida.class);
        }

        @Test
        @DisplayName("EST-01 Solo se carga un reporte de BC VALIDADO o con ERROR_PROCESO")
        void soloReportesValidados() {
            long recibido = recibido(reporteBc(ArchivosSinteticos.reporteBc()));
            assertThatThrownBy(() -> ingesta.cargarReporteErp(recibido)).isInstanceOf(TransicionInvalida.class);

            long liquidacion = recibido(liquidacion("liquidacion-sintetica.xls", ArchivosSinteticos.liquidacion()));
            assertThat(ingesta.validar(liquidacion)).isEqualTo(EstadoArchivo.VALIDADO);
            assertThatThrownBy(() -> ingesta.cargarReporteErp(liquidacion))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("no es un reporte de BC");
        }

        @Test
        @DisplayName("CA-015-03 Un reporte con otra cabecera se rechaza al validar, con su motivo")
        void otraCabecera() {
            long id = recibido(reporteBc(ArchivosSinteticos.reporteBc(hoja -> hoja.getRow(0)
                    .getCell(ArchivosSinteticos.columna(hoja, "Importe para liquidar"))
                    .setCellValue("importe"))));

            assertThat(ingesta.validar(id)).isEqualTo(EstadoArchivo.RECHAZADO);
            assertThat((String) fila(id).get("error_detalle")).contains("Importe para liquidar");
        }

        @Test
        @DisplayName("AP-412 Un reporte sin «Num. Autorización3», que el cruce no usa, se valida igual")
        void sinLaAutorizacionRepetida() {
            long id = recibido(reporteBc(ArchivosSinteticos.reporteBc(hoja -> {
                int columna = ArchivosSinteticos.columna(hoja, "Num. Autorización3");
                int ultima = hoja.getRow(0).getLastCellNum() - 1;
                for (Row fila : hoja) {
                    Cell celda = fila.getCell(columna);
                    if (celda != null) {
                        fila.removeCell(celda);
                    }
                }
                if (columna < ultima) {
                    hoja.shiftColumns(columna + 1, ultima, -1);
                }
            })));

            assertThat(ingesta.validar(id)).isEqualTo(EstadoArchivo.VALIDADO);
            assertThat(fila(id).get("error_detalle")).isNull();
        }

        @Test
        @DisplayName("CP-015-03-8 Un reporte con otra cabecera se rechaza por la cabecera sin leer sus filas (AP-341)")
        void otraCabeceraSinLeerLasFilas() {
            long id = recibido(reporteBc(ArchivosSinteticos.reporteBc(hoja -> {
                hoja.getRow(0)
                        .getCell(ArchivosSinteticos.columna(hoja, "Importe para liquidar"))
                        .setCellValue("importe");
                // Si se leyeran las filas, esta celda rechazaría el archivo con otro motivo (SEC-052)
                hoja.getRow(1)
                        .createCell(ArchivosSinteticos.columna(hoja, "Num. Voucher"))
                        .setCellErrorValue(FormulaError.DIV0.getCode());
            })));

            assertThat(ingesta.validar(id)).isEqualTo(EstadoArchivo.RECHAZADO);
            assertThat((String) fila(id).get("error_detalle"))
                    .contains("La cabecera no es la del layout")
                    .doesNotContain("celda con error");
        }

        @Test
        @DisplayName("AP-190 Un reporte sin ninguna partida que cargar se rechaza: no retira la carga vigente")
        void sinPartidas() {
            long id = recibido(reporteBc(ArchivosSinteticos.reporteBc(hoja -> {
                int perfil = ArchivosSinteticos.columna(hoja, "Perfil de asiento contable");
                for (int fila = 1; fila <= hoja.getLastRowNum(); fila++) {
                    hoja.getRow(fila).getCell(perfil).setCellValue("clientes generales");
                }
            })));

            assertThat(ingesta.validar(id)).isEqualTo(EstadoArchivo.RECHAZADO);
            assertThat((String) fila(id).get("error_detalle")).contains("ninguna partida");
        }
    }

    /** El almacén real, que en una prueba puede fingir que no está disponible (CA-002-04). */
    static final class AlmacenQuePuedeFallar implements AlmacenArchivos {

        private final AlmacenArchivosVolumen real;
        private final AtomicBoolean fallar = new AtomicBoolean();
        private final AtomicBoolean fallarAlAbrir = new AtomicBoolean();

        AlmacenQuePuedeFallar(AlmacenArchivosVolumen real) {
            this.real = real;
        }

        @Override
        public ArchivoAlmacenado guardar(InputStream contenido, long tamanoMaximoBytes) {
            if (fallar.get()) {
                throw new AlmacenNoDisponible("Almacén no disponible en la prueba", new IOException("sin espacio"));
            }
            return real.guardar(contenido, tamanoMaximoBytes);
        }

        @Override
        public InputStream abrir(String ruta) {
            if (fallarAlAbrir.get()) {
                throw new AlmacenNoDisponible("Almacén no disponible en la prueba", new IOException("sin acceso"));
            }
            return real.abrir(ruta);
        }
    }

    @TestConfiguration
    static class ConAlmacenQuePuedeFallar {

        @Bean
        @Primary
        AlmacenQuePuedeFallar almacenQuePuedeFallar(AlmacenArchivosVolumen real) {
            return new AlmacenQuePuedeFallar(real);
        }
    }
}
