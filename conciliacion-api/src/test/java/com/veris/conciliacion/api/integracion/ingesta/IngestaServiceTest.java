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
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaService;
import com.veris.conciliacion.batch.aplicacion.ingesta.OrigenArchivo;
import com.veris.conciliacion.batch.aplicacion.ingesta.ResultadoRecepcion;
import com.veris.conciliacion.batch.aplicacion.ingesta.TipoInsumo;
import com.veris.conciliacion.batch.aplicacion.parametros.BankPackQueryService;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import com.veris.conciliacion.core.comun.TransicionInvalida;
import com.veris.conciliacion.core.puertos.AlmacenArchivos;
import java.io.ByteArrayInputStream;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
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
            ConfiguracionDePrueba.ENTRADA_RELACION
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
    private JdbcTemplate jdbc;

    @AfterEach
    void almacenDisponible() {
        almacenQuePuedeFallar.fallar.set(false);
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

        assertThat(fila(id).get("error_detalle").toString()).contains("no es un Excel 97-2003");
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
        long id = recibido(manual("reporte-bc.xls", ArchivosSinteticos.excel(), TipoInsumo.PARTIDAS_ABIERTAS_ERP));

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
                .containsEntry("LIQUIDADOS_DI.XLS", "RECHAZADO")
                .containsEntry("LIQUIDADOS_ID.XLS", "VALIDADO")
                .containsEntry("LIQUIDADOS_IDMC.XLS", "RECHAZADO");
        assertThat(motivos.get("LIQUIDADOS_DI.XLS")).contains("no cuadra").contains("valor_total");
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

    /** El almacén real, que en una prueba puede fingir que no está disponible (CA-002-04). */
    static final class AlmacenQuePuedeFallar implements AlmacenArchivos {

        private final AlmacenArchivosVolumen real;
        private final AtomicBoolean fallar = new AtomicBoolean();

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
