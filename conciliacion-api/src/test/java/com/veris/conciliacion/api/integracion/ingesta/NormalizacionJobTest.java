package com.veris.conciliacion.api.integracion.ingesta;

import static org.assertj.core.api.Assertions.assertThat;

import com.veris.conciliacion.api.integracion.BaseDeDatosDePrueba;
import com.veris.conciliacion.api.integracion.ConfiguracionDePrueba;
import com.veris.conciliacion.api.sinteticos.GeneradorDeSinteticos;
import com.veris.conciliacion.batch.aplicacion.ingesta.EntradaArchivo;
import com.veris.conciliacion.batch.aplicacion.ingesta.EstadoArchivo;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaService;
import com.veris.conciliacion.batch.aplicacion.ingesta.OrigenArchivo;
import com.veris.conciliacion.batch.aplicacion.ingesta.ResultadoRecepcion;
import com.veris.conciliacion.batch.aplicacion.ingesta.TipoInsumo;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import com.veris.conciliacion.batch.corrida.LanzadorNormalizacion;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.batch.core.BatchStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * La normalización de la entrega sintética de Diners (HU-015 a HU-017; AP-189) sobre PostgreSQL 18.7 real: el job de
 * un paso {@code NORMALIZAR} escribe a través de los dueños (DEC-057). Datos sintéticos, pendientes de validar con real.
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
@DisplayName("Normalización de la liquidación de Diners (HU-015, HU-016, HU-017)")
class NormalizacionJobTest {

    /** Los vales de la entrega sintética: 19, en 5 bloques (TSK-040). */
    private static final int VALES_DE_LA_ENTREGA = 19;

    private static final int LIQUIDACIONES_DE_LA_ENTREGA = 5;

    @DynamicPropertySource
    static void baseDeDatos(DynamicPropertyRegistry registro) {
        BaseDeDatosDePrueba.registrar(registro);
    }

    @Autowired
    private IngestaService ingesta;

    @Autowired
    private LanzadorNormalizacion normalizacion;

    @Autowired
    private UsuarioQueryService usuarios;

    @Autowired
    private JdbcTemplate jdbc;

    @TempDir
    private Path salida;

    private long zip;

    @BeforeEach
    void recibirYValidarLaEntrega() throws IOException {
        GeneradorDeSinteticos.Resultado sinteticos = GeneradorDeSinteticos.generar(
                Path.of(ConfiguracionDePrueba.RUTA_PACKS),
                salida,
                ArchivosSinteticos.CORTE,
                ArchivosSinteticos.nuevaSemilla());
        ResultadoRecepcion recibido = ingesta.recibir(new EntradaArchivo(
                "entrega.zip",
                OrigenArchivo.SFTP,
                TipoInsumo.LIQUIDACION,
                "diners",
                usuarios.idDelSistema(),
                new ByteArrayInputStream(Files.readAllBytes(sinteticos.entrega()))));
        zip = ((ResultadoRecepcion.Recibido) recibido).archivoId();
        assertThat(ingesta.validar(zip)).isEqualTo(EstadoArchivo.VALIDADO);
    }

    @Test
    @DisplayName("CP-015-01-2 Los vouchers de los tres Excel quedan normalizados en la base, sin edición manual")
    void vouchersNormalizados() {
        assertThat(normalizacion.lanzar(zip)).isEqualTo(BatchStatus.COMPLETED);

        assertThat(contar("SELECT count(*) FROM transacciones_canonicas t JOIN archivos_ingestados a"
                        + " ON a.id = t.archivo_id WHERE a.archivo_padre_id = ? AND t.estado = 'NORMALIZADA'"))
                .isEqualTo(VALES_DE_LA_ENTREGA);
        assertThat(contar("SELECT count(*) FROM transacciones_canonicas t JOIN archivos_ingestados a"
                        + " ON a.id = t.archivo_id WHERE a.archivo_padre_id = ?"
                        + " AND (t.voucher IS NULL OR t.lote IS NULL OR t.autorizacion IS NULL OR t.es_rechazo)"))
                .as("con sus llaves y sin rechazos, que se deciden en la pieza 6 (AP-189)")
                .isZero();
        assertThat(jdbc.queryForList(
                        "SELECT DISTINCT a.estado FROM archivos_ingestados a WHERE a.archivo_padre_id = ?",
                        String.class,
                        zip))
                .as("los archivos siguen VALIDADO hasta la corrida (AP-189)")
                .containsExactly("VALIDADO");
    }

    @Test
    @DisplayName("CP-016-01-2 Las liquidaciones suman solo el detalle, y el archivo anota cuántos vouchers y cuánto")
    void liquidacionesYTotales() {
        normalizacion.lanzar(zip);

        assertThat(contar("SELECT count(*) FROM liquidaciones l JOIN archivos_ingestados a ON a.id = l.archivo_id"
                        + " WHERE a.archivo_padre_id = ? AND l.estado = 'ABIERTA'"))
                .isEqualTo(LIQUIDACIONES_DE_LA_ENTREGA);
        assertThat(contar("SELECT count(*) FROM liquidaciones l JOIN archivos_ingestados a ON a.id = l.archivo_id"
                        + " WHERE a.archivo_padre_id = ? AND l.total_bruto <> (SELECT sum(t.valor_bruto)"
                        + " FROM transacciones_canonicas t WHERE t.liquidacion_id = l.id)"))
                .as("el total de cada liquidación es la suma de sus vouchers")
                .isZero();
        assertThat(contar("SELECT count(*) FROM archivos_ingestados a WHERE a.archivo_padre_id = ?"
                        + " AND a.total_registros = (SELECT count(*) FROM transacciones_canonicas t"
                        + " WHERE t.archivo_id = a.id) AND a.total_monto = (SELECT sum(t.valor_bruto)"
                        + " FROM transacciones_canonicas t WHERE t.archivo_id = a.id)"))
                .isEqualTo(3);
    }

    @Test
    @DisplayName(
            "CP-016-02-2 Vouchers más excluidos más apartados más observados es el total de registros de cada Excel")
    void ecuacionDeRegistros() {
        normalizacion.lanzar(zip);

        List<Map<String, Object>> archivos = jdbc.queryForList(
                "SELECT total_registros, metadatos::text AS metadatos FROM archivos_ingestados"
                        + " WHERE archivo_padre_id = ?",
                zip);
        assertThat(archivos).hasSize(3);
        for (Map<String, Object> archivo : archivos) {
            Map<String, Object> registros = jdbc.queryForMap(
                    "SELECT (m->'registros'->>'leidos')::int AS leidos,"
                            + " (SELECT coalesce(sum(value::int), 0) FROM jsonb_each_text(m->'registros'->'excluidos'))"
                            + " AS excluidos, jsonb_array_length(m->'registros'->'apartados') AS apartados,"
                            + " jsonb_array_length(m->'registros'->'observadas') AS observadas"
                            + " FROM (SELECT CAST(? AS jsonb) AS m) x",
                    archivo.get("metadatos"));
            assertThat((int) archivo.get("total_registros")
                            + ((Number) registros.get("excluidos")).intValue()
                            + ((Number) registros.get("apartados")).intValue()
                            + ((Number) registros.get("observadas")).intValue())
                    .isEqualTo(registros.get("leidos"));
        }
    }

    @Test
    @DisplayName("AP-188 La marca va por archivo: Visa y Mastercard por su Excel, el de Diners y Discover sin marca")
    void marcaPorArchivo() {
        normalizacion.lanzar(zip);

        Map<String, Object> marcas = jdbc.queryForMap(
                "SELECT count(*) FILTER (WHERE t.marca = 'VISA') AS visa,"
                        + " count(*) FILTER (WHERE t.marca = 'MASTERCARD') AS mastercard,"
                        + " count(*) FILTER (WHERE t.marca IS NULL) AS sin_marca"
                        + " FROM transacciones_canonicas t JOIN archivos_ingestados a ON a.id = t.archivo_id"
                        + " WHERE a.archivo_padre_id = ?",
                zip);
        assertThat(marcas)
                .containsEntry("visa", 5L)
                .containsEntry("mastercard", 4L)
                .containsEntry("sin_marca", 10L);
    }

    @Test
    @DisplayName("AP-188 El registro original no lleva el nombre del titular, y conserva el resto de columnas")
    void rawSinDatoPersonal() {
        normalizacion.lanzar(zip);

        assertThat(contar("SELECT count(*) FROM transacciones_canonicas t JOIN archivos_ingestados a"
                        + " ON a.id = t.archivo_id WHERE a.archivo_padre_id = ? AND (t.raw -> 'EUFKXT') IS NOT NULL"))
                .isZero();
        assertThat(contar("SELECT count(*) FROM transacciones_canonicas t JOIN archivos_ingestados a"
                        + " ON a.id = t.archivo_id WHERE a.archivo_padre_id = ? AND (t.raw -> 'EUNUVA') IS NOT NULL"
                        + " AND t.hash_linea ~ '^[0-9a-f]{64}$'"))
                .isEqualTo(VALES_DE_LA_ENTREGA);
    }

    @Test
    @DisplayName("RNF-050 Volver a normalizar el mismo archivo no duplica nada")
    void sinDuplicar() {
        normalizacion.lanzar(zip);
        int vouchers = contar("SELECT count(*) FROM transacciones_canonicas t JOIN archivos_ingestados a"
                + " ON a.id = t.archivo_id WHERE a.archivo_padre_id = ?");
        BigDecimal monto = jdbc.queryForObject(
                "SELECT sum(total_monto) FROM archivos_ingestados WHERE archivo_padre_id = ?", BigDecimal.class, zip);

        assertThat(normalizacion.lanzar(zip)).isEqualTo(BatchStatus.COMPLETED);

        assertThat(contar("SELECT count(*) FROM transacciones_canonicas t JOIN archivos_ingestados a"
                        + " ON a.id = t.archivo_id WHERE a.archivo_padre_id = ?"))
                .isEqualTo(vouchers);
        assertThat(jdbc.queryForObject(
                        "SELECT sum(total_monto) FROM archivos_ingestados WHERE archivo_padre_id = ?",
                        BigDecimal.class,
                        zip))
                .isEqualByComparingTo(monto);
    }

    private int contar(String consulta) {
        return jdbc.queryForObject(consulta, Integer.class, zip);
    }
}
