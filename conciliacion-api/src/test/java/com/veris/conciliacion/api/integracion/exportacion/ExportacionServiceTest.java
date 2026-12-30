package com.veris.conciliacion.api.integracion.exportacion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.veris.conciliacion.api.integracion.BaseDeDatosDePrueba;
import com.veris.conciliacion.api.integracion.ConfiguracionDePrueba;
import com.veris.conciliacion.api.integracion.corrida.EscenarioDeConciliacion;
import com.veris.conciliacion.api.integracion.corrida.EscenarioDeConciliacion.Escenario;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaService;
import com.veris.conciliacion.batch.aplicacion.exportacion.ExportacionNoValida;
import com.veris.conciliacion.batch.aplicacion.exportacion.ExportacionService;
import com.veris.conciliacion.batch.aplicacion.exportacion.ExportacionService.ArchivoGenerado;
import com.veris.conciliacion.batch.aplicacion.exportacion.ExportacionService.Descarga;
import com.veris.conciliacion.batch.aplicacion.exportacion.ExportacionService.Solicitud;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaService;
import com.veris.conciliacion.batch.aplicacion.parametros.BankPackQueryService;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import com.veris.conciliacion.core.exporterp.ArchivoContable;
import com.veris.conciliacion.core.expresiones.Valor;
import com.veris.conciliacion.core.pack.BankPack;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
 * El archivo de cuentas por cobrar para BC (HU-043; FLN-10; AP-192) sobre PostgreSQL 18.7 real, después de conciliar la
 * entrega sintética de Diners: 14 vales conciliados y 5 errores abiertos. Formato provisional (G-16), datos sintéticos.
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
@DisplayName("Archivo de cuentas por cobrar para BC (HU-043)")
class ExportacionServiceTest {

    /** El archivo para el ERP de Diners: 15 columnas, de las que van pobladas estas (por posición, desde 0). */
    private static final int COLUMNAS_DEL_ARCHIVO = 15;

    private static final Set<Integer> COLUMNAS_POBLADAS = Set.of(0, 2, 4, 12, 13, 14);

    private static final int CONCILIADOS = 14;
    private static final LocalDate FECHA_CONTABLE = LocalDate.of(2026, 12, 3);
    private static final List<String> CXC = List.of(ExportacionService.PLANTILLA_CXC);

    @DynamicPropertySource
    static void baseDeDatos(DynamicPropertyRegistry registro) {
        BaseDeDatosDePrueba.registrar(registro);
    }

    @Autowired
    private ExportacionService exportaciones;

    @Autowired
    private IngestaService ingesta;

    @Autowired
    private CorridaService corridas;

    @Autowired
    private UsuarioQueryService usuarios;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private BankPackQueryService packs;

    @TempDir
    private Path salida;

    private EscenarioDeConciliacion escenarios() {
        return new EscenarioDeConciliacion(ingesta, corridas, usuarios, jdbc);
    }

    /** Una entrega conciliada, con su corrida completada y cuadrada. */
    private Escenario conciliado() throws IOException {
        Escenario escenario = escenarios().preparar(salida);
        escenarios().conciliar(escenario);
        return escenario;
    }

    private ArchivoGenerado generar(Escenario escenario) {
        return exportaciones
                .generar(new Solicitud(escenario.corteId(), FECHA_CONTABLE, CXC, true), usuarios.idDelSistema())
                .archivos()
                .getFirst();
    }

    private int contar(String consulta, Object... parametros) {
        return jdbc.queryForObject(consulta, Integer.class, parametros);
    }

    @Test
    @DisplayName(
            "CP-043-01-2 Del corte conciliado sale el archivo, sin edición manual, y sus vouchers quedan exportados")
    void generar() throws IOException {
        Escenario escenario = conciliado();
        BigDecimal conciliado = jdbc.queryForObject(
                "SELECT sum(valor_bruto) FROM transacciones_canonicas WHERE corte_id = ? AND estado = 'CONCILIADA'",
                BigDecimal.class,
                escenario.corteId());

        ArchivoGenerado archivo = generar(escenario);

        assertThat(archivo.totalLineas()).isEqualTo(CONCILIADOS);
        assertThat(archivo.totalValor().valor()).isEqualByComparingTo(conciliado);
        assertThat(archivo.estado()).isEqualTo("GENERADA");
        assertThat(archivo.nombre()).startsWith("cxc-diners-").endsWith("-2026-12-03.csv");
        assertThat(contar(
                        "SELECT count(*) FROM transacciones_canonicas WHERE corte_id = ? AND estado = 'EXPORTADA'",
                        escenario.corteId()))
                .isEqualTo(CONCILIADOS);
        assertThat(contar("SELECT count(*) FROM exportacion_detalle WHERE exportacion_id = ?", archivo.id()))
                .isEqualTo(CONCILIADOS);
        assertThat(contar(
                        "SELECT count(*) FROM auditoria WHERE accion = 'EXPORT_GENERADA' AND registro_id = ?",
                        archivo.id()))
                .isOne();
    }

    @Test
    @DisplayName("CP-043-03-2 La descarga es el archivo exacto, con su huella: la cabecera del archivo de VERIS y una"
            + " línea por voucher, con las 15 columnas, las 6 de siempre pobladas y una sola fecha (AP-260, B-04)")
    void descargar() throws IOException {
        ArchivoGenerado archivo = generar(conciliado());

        Descarga descarga = exportaciones.descargar(archivo.id(), usuarios.idDelSistema());

        assertThat(sha256(descarga.contenido())).isEqualTo(archivo.hash()).isEqualTo(descarga.hash());
        String texto = new String(descarga.contenido(), StandardCharsets.UTF_8);
        assertThat(texto)
                .as("UTF-8 sin BOM y fin de línea LF")
                .doesNotStartWith("\uFEFF")
                .doesNotContain("\r");
        List<String> lineas = texto.lines().toList();
        assertThat(lineas).hasSize(CONCILIADOS + 1);
        assertThat(lineas.getFirst())
                .isEqualTo("Cuenta|Factura |Fecha|Número de Transacción|Valor|Cod Impuesto|Retención"
                        + "|Fecha de retención|Aut Electrónica|Autorización|Electrónico|Tipo Impuesto|Lote|Voucher"
                        + "|Asiento");
        List<String> vales = lineas.subList(1, lineas.size());
        assertThat(vales).allSatisfy(linea -> {
            String[] columnas = linea.split("\\|", -1);
            assertThat(columnas).hasSize(COLUMNAS_DEL_ARCHIVO);
            for (int i = 0; i < COLUMNAS_DEL_ARCHIVO; i++) {
                assertThat(columnas[i].isEmpty())
                        .as("columna %d: solo van pobladas Cuenta, Fecha, Valor, Lote, Voucher y Asiento", i + 1)
                        .isEqualTo(!COLUMNAS_POBLADAS.contains(i));
            }
            assertThat(columnas[2]).as("la fecha contable, DD/MM/AAAA").isEqualTo("03/12/2026");
            assertThat(columnas[4])
                    .as("importe con punto y uno o dos decimales, sin un cero final en el segundo (AP-491)")
                    .matches("[0-9]+\\.[0-9][1-9]?");
        });
        assertThat(vales)
                .as("las llaves van como están en BC, con sus ceros a la izquierda (AP-188)")
                .anySatisfy(linea -> assertThat(linea.split("\\|", -1)[12]).startsWith("00"));
        assertThat(contar(
                        "SELECT count(*) FROM auditoria WHERE accion = 'CSV_DESCARGADO' AND registro_id = ?",
                        archivo.id()))
                .isOne();
    }

    @Test
    @DisplayName("CP-043-01-7 El pack de Diners escribe el archivo con la forma exacta del que entregó VERIS: sus 15"
            + " nombres, y el valor sin el cero del segundo decimal (AP-491)")
    void formaDelArchivoDeVeris() {
        BankPack diners = packs.packDe("diners").orElseThrow().pack();

        ArchivoContable.Serializado archivo = ArchivoContable.serializar(
                diners.plantillasContables().getFirst(),
                diners.formatoCsv().orElseThrow(),
                List.of(campos("100.00"), campos("25.50"), campos("25.04")),
                "valor_total");

        assertThat(archivo.contenido())
                .isEqualTo("Cuenta|Factura |Fecha|Número de Transacción|Valor|Cod Impuesto|Retención"
                        + "|Fecha de retención|Aut Electrónica|Autorización|Electrónico|Tipo Impuesto|Lote|Voucher"
                        + "|Asiento\n"
                        + "RUC-SINT-01||03/12/2026||100.0||||||||777|4521|ASIENTO-SINT-1\n"
                        + "RUC-SINT-01||03/12/2026||25.5||||||||777|4521|ASIENTO-SINT-1\n"
                        + "RUC-SINT-01||03/12/2026||25.04||||||||777|4521|ASIENTO-SINT-1\n");
    }

    /** Una línea inventada, con los campos que usa la plantilla. */
    private static Map<String, Valor> campos(String valor) {
        return Map.of(
                "cuenta_liquidador_ruc", Valor.texto("RUC-SINT-01"),
                "fecha_contable", Valor.fecha(FECHA_CONTABLE),
                "valor_total", Valor.numero(new BigDecimal(valor)),
                "lote", Valor.texto("777"),
                "voucher", Valor.texto("4521"),
                "asiento", Valor.texto("ASIENTO-SINT-1"));
    }

    @Test
    @DisplayName("CP-020-01-1 Un vale con una propuesta sin confirmar no entra en el archivo, y las opciones lo avisan")
    void propuestaSinConfirmar() throws IOException {
        Escenario escenario = escenarios().preparar(salida);
        escenarios().cargarReporteConOtraFecha(escenario, 1);
        escenarios().conciliar(escenario);
        long propuesto = jdbc.queryForObject(
                "SELECT id FROM transacciones_canonicas WHERE corte_id = ? AND estado = 'PROPUESTA_DEBIL'",
                Long.class,
                escenario.corteId());

        assertThat(exportaciones.opciones(escenario.corteId()).debilesPendientes())
                .isOne();
        ArchivoGenerado archivo = generar(escenario);

        assertThat(archivo.totalLineas()).isEqualTo(CONCILIADOS - 1);
        assertThat(contar(
                        "SELECT count(*) FROM exportacion_detalle WHERE exportacion_id = ? AND transaccion_id = ?",
                        archivo.id(),
                        propuesto))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "SELECT estado FROM transacciones_canonicas WHERE id = ?", String.class, propuesto))
                .isEqualTo("PROPUESTA_DEBIL");
    }

    @Test
    @DisplayName("CP-020-01-5 Un vale conciliado con otra autorización entra en el archivo sin que nadie lo confirme"
            + " (AP-542)")
    void otraAutorizacionEntraEnElArchivo() throws IOException {
        Escenario escenario = escenarios().preparar(salida);
        escenarios().cargarReporteConNovedadesDeCaja(escenario);
        escenarios().conciliar(escenario);
        long vale = jdbc.queryForObject(
                "SELECT t.id FROM matches m JOIN transacciones_canonicas t ON t.id = m.transaccion_id"
                        + " WHERE t.corte_id = ? AND m.regla_aplicada = 'vale-cxc-por-fecha'",
                Long.class,
                escenario.corteId());

        assertThat(exportaciones.opciones(escenario.corteId()).debilesPendientes())
                .isZero();
        ArchivoGenerado archivo = generar(escenario);

        assertThat(archivo.totalLineas()).isEqualTo(CONCILIADOS - 1);
        assertThat(contar(
                        "SELECT count(*) FROM exportacion_detalle WHERE exportacion_id = ? AND transaccion_id = ?",
                        archivo.id(),
                        vale))
                .isOne();
    }

    @Test
    @DisplayName("CP-043-04-1 Generarlo otra vez no se admite y ningún voucher queda en dos archivos")
    void sinRepetir() throws IOException {
        Escenario escenario = conciliado();
        ArchivoGenerado primero = generar(escenario);

        assertThatThrownBy(() -> generar(escenario))
                .isInstanceOf(ExportacionNoValida.class)
                .hasMessageContaining("ya se exportaron");
        assertThat(contar(
                        "SELECT count(*) FROM exportacion_detalle d JOIN exportaciones_erp e ON e.id = d.exportacion_id"
                                + " WHERE e.corte_id = ?",
                        escenario.corteId()))
                .isEqualTo(primero.totalLineas());
    }

    @Test
    @DisplayName("AP-192 Con errores abiertos, solo se genera si se confirma la exportación parcial")
    void erroresAbiertos() throws IOException {
        Escenario escenario = conciliado();

        assertThatThrownBy(() -> exportaciones.generar(
                        new Solicitud(escenario.corteId(), FECHA_CONTABLE, CXC, false), usuarios.idDelSistema()))
                .isInstanceOf(ExportacionNoValida.class)
                .hasMessageContaining("5 errores abiertos");
    }

    @Test
    @DisplayName("CP-024-02-2 Si la corrida del corte no cuadra, no se genera el archivo")
    void corridaQueNoCuadra() throws IOException {
        Escenario escenario = escenarios().preparar(salida);
        jdbc.update(
                "UPDATE archivos_ingestados SET metadatos = jsonb_set(metadatos,"
                        + " '{registros,declarado,importes,valor_total}', '\"0.01\"') WHERE id = (SELECT min(id)"
                        + " FROM archivos_ingestados WHERE archivo_padre_id = ?)",
                escenario.zip());
        long corrida = escenarios().conciliar(escenario);
        assertThat(escenarios().estado(corrida)).isEqualTo("COMPLETADA");

        assertThatThrownBy(() -> generar(escenario))
                .isInstanceOf(ExportacionNoValida.class)
                .hasMessageContaining("no cuadra");
    }

    @Test
    @DisplayName("AP-192 Sin corrida completada, o con otra plantilla que la de cuentas por cobrar, no se genera")
    void sinCorridaOConOtraPlantilla() throws IOException {
        Escenario escenario = escenarios().preparar(salida);

        assertThatThrownBy(() -> generar(escenario))
                .isInstanceOf(ExportacionNoValida.class)
                .hasMessageContaining("ninguna corrida completada");
        assertThatThrownBy(() -> exportaciones.generar(
                        new Solicitud(escenario.corteId(), FECHA_CONTABLE, List.of("OTRAS_CXP"), true),
                        usuarios.idDelSistema()))
                .isInstanceOf(ExportacionNoValida.class)
                .hasMessageContaining("solo se genera la plantilla");
    }

    private static String sha256(byte[] contenido) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(contenido));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
