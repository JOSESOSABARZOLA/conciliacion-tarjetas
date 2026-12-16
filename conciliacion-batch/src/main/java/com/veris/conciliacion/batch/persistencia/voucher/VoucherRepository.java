package com.veris.conciliacion.batch.persistencia.voucher;

import com.veris.conciliacion.batch.persistencia.compartido.ListaDeIds;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * {@code transacciones_canonicas}, con JDBC y por lotes (DEC-031). Inserta vouchers {@code NORMALIZADA}; su estado lo
 * cambia después {@code EstadoVoucherService}, el único que puede (COMPONENT_CATALOG §5).
 */
@Repository
public class VoucherRepository {

    /** Las columnas canónicas que se pueden escribir al normalizar. */
    public static final Set<String> COLUMNAS_CANONICAS = Set.of(
            "lote",
            "referencia",
            "autorizacion",
            "voucher",
            "numero_liquidacion",
            "fecha_transaccion",
            "fecha_proceso",
            "valor_bruto",
            "valor_neto",
            "codigo_establecimiento",
            "codigo_comercio",
            "sede",
            "marca",
            "causal_rechazo");

    /** Un voucher normalizado listo para insertar; {@code columnas} va por nombre de columna. */
    public record VoucherNuevo(
            long archivoId,
            long bancoId,
            Long liquidacionId,
            long corteId,
            long bankPackId,
            int nroLinea,
            Map<String, Object> columnas,
            boolean esRechazo,
            String hashLinea,
            String raw,
            String valoresOriginales) {}

    /** Un voucher, con lo que la corrida necesita de él; {@code llaves} van por nombre de columna. */
    public record VoucherFila(
            long id,
            long archivoId,
            Long liquidacionId,
            long corteId,
            Map<String, String> llaves,
            BigDecimal valorBruto,
            boolean esRechazo,
            String estado,
            String raw) {}

    /** Las columnas de llaves de cruce que se leen de un voucher. */
    public static final List<String> COLUMNAS_DE_LLAVE = List.of("lote", "voucher", "autorizacion", "referencia");

    /**
     * Un vale con lo que necesita el cruce y nada más: sin su registro original, que el cruce no usa.
     *
     * @param llaves sus valores por campo canónico ({@link #LLAVES})
     */
    public record ValeACruzar(long id, Map<String, String> llaves, BigDecimal valorBruto, boolean esRechazo) {}

    /**
     * Con qué se lee, como texto, cada campo canónico que puede ser llave de un nivel del cruce (DOC-013 §3.2.3): las
     * llaves de texto, tal cual; el total del vale, siempre con dos decimales; y la fecha del vale.
     */
    public static final Map<String, String> LLAVES = llaves();

    private static Map<String, String> llaves() {
        Map<String, String> llaves = new LinkedHashMap<>();
        llaves.put("lote", "lote");
        llaves.put("voucher", "voucher");
        llaves.put("autorizacion", "autorizacion");
        llaves.put("referencia", "referencia");
        llaves.put("valor_total", "CAST(valor_bruto AS text)");
        llaves.put("fecha_vale", "to_char(fecha_transaccion, 'YYYY-MM-DD')");
        return Collections.unmodifiableMap(llaves);
    }

    /** Cuántos vouchers hay en un estado y cuánto suman. */
    public record RecuentoFila(String estado, long vouchers, BigDecimal valor) {}

    private static final String INSERTAR = """
            INSERT INTO transacciones_canonicas (
                archivo_id, banco_id, liquidacion_id, corte_id, bank_pack_id, nro_linea,
                lote, referencia, autorizacion, voucher, numero_liquidacion, fecha_transaccion, fecha_proceso,
                valor_bruto, valor_neto, codigo_establecimiento, codigo_comercio, sede, marca, causal_rechazo,
                estado, es_rechazo, hash_linea, raw, valores_originales)
            VALUES (
                :archivo_id, :banco_id, :liquidacion_id, :corte_id, :bank_pack_id, :nro_linea,
                :lote, :referencia, :autorizacion, :voucher, :numero_liquidacion, :fecha_transaccion, :fecha_proceso,
                :valor_bruto, :valor_neto, :codigo_establecimiento, :codigo_comercio, :sede, :marca, :causal_rechazo,
                'NORMALIZADA', :es_rechazo, :hash_linea, CAST(:raw AS jsonb), CAST(:valores_originales AS jsonb))
            ON CONFLICT (archivo_id, nro_linea, fecha_transaccion) DO NOTHING
            """;

    private final NamedParameterJdbcTemplate plantilla;
    private final JdbcClient jdbc;

    public VoucherRepository(NamedParameterJdbcTemplate plantilla, JdbcClient jdbc) {
        this.plantilla = plantilla;
        this.jdbc = jdbc;
    }

    /** Crea, si falta, la partición mensual de cada mes (PMD-09; función de V002). */
    public void asegurarParticiones(Set<LocalDate> meses) {
        for (LocalDate mes : meses) {
            jdbc.sql("SELECT fn_asegurar_particion_mensual('transacciones_canonicas', :mes)")
                    .param("mes", mes)
                    .query((fila, n) -> 1)
                    .list();
        }
    }

    /**
     * Inserta los vouchers en un solo lote. Una línea ya insertada no se duplica ({@code ux_tc_linea}): volver a
     * normalizar el archivo no cambia nada.
     *
     * @return cuántos se insertaron
     */
    public int insertar(List<VoucherNuevo> vouchers) {
        SqlParameterSource[] lote =
                vouchers.stream().map(VoucherRepository::parametros).toArray(SqlParameterSource[]::new);
        // Se cuenta antes y después, y no con lo que devuelve el lote: con el lote reescrito (OPT-04 (a)) el
        // controlador devuelve SUCCESS_NO_INFO (-2) por sentencia, y ON CONFLICT DO NOTHING no dice cuáles entraron
        Set<Long> archivos = vouchers.stream().map(VoucherNuevo::archivoId).collect(Collectors.toSet());
        long antes = contarDe(archivos);
        plantilla.batchUpdate(INSERTAR, lote);
        return Math.toIntExact(contarDe(archivos) - antes);
    }

    /** Cuántas filas tienen unos archivos, contando las que insertó esta transacción. */
    private long contarDe(Set<Long> archivos) {
        if (archivos.isEmpty()) {
            return 0;
        }
        Long filas = plantilla.queryForObject(
                "SELECT count(*) FROM transacciones_canonicas WHERE archivo_id IN (:archivos)",
                new MapSqlParameterSource("archivos", archivos),
                Long.class);
        return filas == null ? 0 : filas;
    }

    /** Los vouchers de unos archivos, en orden de id. */
    public List<VoucherFila> deLosArchivos(List<Long> archivos) {
        return consultar("archivo_id", archivos);
    }

    /** Los vouchers de un corte en un estado, en orden de id. */
    public List<VoucherFila> deCorteYEstado(long corteId, String estado) {
        return jdbc.sql("""
                        SELECT id, archivo_id, liquidacion_id, corte_id, lote, voucher, autorizacion, referencia,
                               valor_bruto, es_rechazo, estado, CAST(raw AS text) AS raw
                        FROM transacciones_canonicas WHERE corte_id = :corte AND estado = :estado ORDER BY id
                        """)
                .param("corte", corteId)
                .param("estado", estado)
                .query(VoucherRepository::fila)
                .list();
    }

    /** Unos vouchers por su id, en orden de id. */
    public List<VoucherFila> porIds(List<Long> ids) {
        return consultar("id", ids);
    }

    /** Los vales de unos archivos, como los necesita el cruce, en orden de id. */
    public List<ValeACruzar> aCruzarDeLosArchivos(List<Long> archivos) {
        return aCruzar("archivo_id", archivos);
    }

    /** La causal de rechazo de unos vales, por su id; un vale sin causal no aparece (AP-280). */
    public Map<Long, String> causalesDeRechazo(List<Long> ids) {
        Map<Long, String> causales = new HashMap<>();
        if (ids.isEmpty()) {
            return causales;
        }
        jdbc.sql("SELECT id, causal_rechazo FROM transacciones_canonicas"
                        + " WHERE id = ANY(CAST(:ids AS bigint[])) AND causal_rechazo IS NOT NULL")
                .param("ids", ListaDeIds.comoArreglo(ids))
                .query((fila, n) -> causales.put(fila.getLong("id"), fila.getString("causal_rechazo")))
                .list();
        return causales;
    }

    /**
     * Los vales normalizados de unos archivos, sin los rechazos, cuya liquidación ya pagó el banco: los que cruza la
     * conciliación (AP-293, D-O2). Un vale sin liquidación espera al banco.
     */
    public List<Long> normalizadosDeLiquidacionesPagadas(List<Long> archivos) {
        if (archivos.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("""
                        SELECT t.id FROM transacciones_canonicas t
                        JOIN liquidaciones l ON l.id = t.liquidacion_id
                        WHERE t.archivo_id IN (:archivos) AND t.estado = 'NORMALIZADA' AND NOT t.es_rechazo
                          AND l.estado = 'CONCILIADA_BANCO'
                        ORDER BY t.id
                        """).param("archivos", archivos).query(Long.class).list();
    }

    /** Cuántos vales del corte hay en un estado. */
    public long contarDelCorte(long corteId, String estado) {
        return jdbc.sql("SELECT count(*) FROM transacciones_canonicas WHERE corte_id = :corte AND estado = :estado")
                .param("corte", corteId)
                .param("estado", estado)
                .query(Long.class)
                .single();
    }

    /** Unos vales por su id, como los necesita el cruce, en orden de id. */
    public List<ValeACruzar> aCruzarPorIds(List<Long> ids) {
        return aCruzar("id", ids);
    }

    private List<ValeACruzar> aCruzar(String filtro, List<Long> valores) {
        if (valores.isEmpty()) {
            return List.of();
        }
        StringBuilder columnas = new StringBuilder();
        LLAVES.forEach((llave, expresion) ->
                columnas.append(", ").append(expresion).append(" AS llave_").append(llave));
        return jdbc.sql("SELECT id, valor_bruto, es_rechazo" + columnas + " FROM transacciones_canonicas WHERE "
                        + filtro + " = ANY(CAST(:valores AS bigint[])) ORDER BY id")
                .param("valores", ListaDeIds.comoArreglo(valores))
                .query((fila, n) -> {
                    Map<String, String> llaves = new HashMap<>();
                    for (String llave : LLAVES.keySet()) {
                        llaves.put(llave, fila.getString("llave_" + llave));
                    }
                    return new ValeACruzar(
                            fila.getLong("id"),
                            llaves,
                            fila.getBigDecimal("valor_bruto"),
                            fila.getBoolean("es_rechazo"));
                })
                .list();
    }

    private List<VoucherFila> consultar(String filtro, List<Long> valores) {
        if (valores.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("""
                        SELECT id, archivo_id, liquidacion_id, corte_id, lote, voucher, autorizacion, referencia,
                               valor_bruto, es_rechazo, estado, CAST(raw AS text) AS raw
                        FROM transacciones_canonicas WHERE %s = ANY(CAST(:valores AS bigint[])) ORDER BY id
                        """.formatted(filtro))
                .param("valores", ListaDeIds.comoArreglo(valores))
                .query(VoucherRepository::fila)
                .list();
    }

    /**
     * Pasa los vouchers de un estado a otro; los que ya no están en el de partida no cambian, así que repetirlo no
     * cambia nada.
     *
     * @return cuántos cambiaron
     */
    public int cambiarEstado(List<Long> vouchers, String desde, String hasta) {
        if (vouchers.isEmpty()) {
            return 0;
        }
        return jdbc.sql(
                        "UPDATE transacciones_canonicas SET estado = :hasta WHERE id = ANY(CAST(:ids AS bigint[])) AND estado = :desde")
                .param("hasta", hasta)
                .param("ids", ListaDeIds.comoArreglo(vouchers))
                .param("desde", desde)
                .update();
    }

    /** Los vales de archivos anulados (AP-321): quedan anulados, en el estado que estuvieran. */
    public int anularDeArchivos(List<Long> archivos) {
        return jdbc.sql("UPDATE transacciones_canonicas SET estado = 'ANULADA'"
                        + " WHERE archivo_id IN (:archivos) AND estado <> 'ANULADA'")
                .param("archivos", archivos)
                .update();
    }

    public List<RecuentoFila> recuentoPorEstado(List<Long> archivos) {
        if (archivos.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("""
                        SELECT estado, count(*) AS vouchers, coalesce(sum(valor_bruto), 0) AS valor
                        FROM transacciones_canonicas WHERE archivo_id IN (:archivos) GROUP BY estado ORDER BY estado
                        """)
                .param("archivos", archivos)
                .query((fila, n) -> new RecuentoFila(
                        fila.getString("estado"), fila.getLong("vouchers"), fila.getBigDecimal("valor")))
                .list();
    }

    private static VoucherFila fila(ResultSet fila, int numero) throws SQLException {
        Map<String, String> llaves = new TreeMap<>();
        for (String columna : COLUMNAS_DE_LLAVE) {
            llaves.put(columna, fila.getString(columna));
        }
        return new VoucherFila(
                fila.getLong("id"),
                fila.getLong("archivo_id"),
                fila.getObject("liquidacion_id", Long.class),
                fila.getLong("corte_id"),
                llaves,
                fila.getBigDecimal("valor_bruto"),
                fila.getBoolean("es_rechazo"),
                fila.getString("estado"),
                fila.getString("raw"));
    }

    public int contarDelArchivo(long archivoId) {
        return jdbc.sql("SELECT count(*) FROM transacciones_canonicas WHERE archivo_id = :archivo")
                .param("archivo", archivoId)
                .query(Integer.class)
                .single();
    }

    private static SqlParameterSource parametros(VoucherNuevo voucher) {
        Map<String, Object> valores = new TreeMap<>();
        COLUMNAS_CANONICAS.forEach(
                columna -> valores.put(columna, voucher.columnas().get(columna)));
        valores.put("archivo_id", voucher.archivoId());
        valores.put("banco_id", voucher.bancoId());
        valores.put("liquidacion_id", voucher.liquidacionId());
        valores.put("corte_id", voucher.corteId());
        valores.put("bank_pack_id", voucher.bankPackId());
        valores.put("nro_linea", voucher.nroLinea());
        valores.put("es_rechazo", voucher.esRechazo());
        valores.put("hash_linea", voucher.hashLinea());
        valores.put("raw", voucher.raw());
        valores.put("valores_originales", voucher.valoresOriginales());
        return new MapSqlParameterSource(valores);
    }

    /** Lo que lleva el texto de un sobrante (RB-23) y su valor, por vale. */
    public record ValeDelSobranteFila(
            long id,
            long bancoId,
            String numeroLiquidacion,
            String lote,
            String referencia,
            LocalDate fecha,
            String autorizacion,
            BigDecimal valorBruto,
            String estado) {}

    public List<ValeDelSobranteFila> paraSobrante(List<Long> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("""
                        SELECT id, banco_id, numero_liquidacion, lote, referencia, fecha_transaccion, autorizacion,
                               valor_bruto, estado
                        FROM transacciones_canonicas WHERE id = ANY(CAST(:ids AS bigint[])) ORDER BY id
                        """)
                .param("ids", ListaDeIds.comoArreglo(ids))
                .query((fila, n) -> new ValeDelSobranteFila(
                        fila.getLong("id"),
                        fila.getLong("banco_id"),
                        fila.getString("numero_liquidacion"),
                        fila.getString("lote"),
                        fila.getString("referencia"),
                        fila.getObject("fecha_transaccion", LocalDate.class),
                        fila.getString("autorizacion"),
                        fila.getBigDecimal("valor_bruto"),
                        fila.getString("estado")))
                .list();
    }

    /**
     * Las sumas de los vales de una liquidación, como la tabla dinámica de la analista (AP-286): cuántos son, su comisión,
     * su valor a pagar y sus retenciones de IVA y de renta. Con ellas se sabe cuánto deposita el liquidador (DIN-15).
     */
    public record SumasDeLiquidacion(
            int vales, BigDecimal comision, BigDecimal valorPago, BigDecimal retencionIva, BigDecimal retencionRenta) {}

    /**
     * Por cada liquidación, las sumas de sus vales sin los rechazados ni los anulados (DIN-12, DIN-15; AP-226, AP-260,
     * AP-286). La comisión y las retenciones son los cálculos COMISION, IVA y RENTA vigentes de cada vale; el LATERAL
     * agregado da una sola fila por vale, así que el valor a pagar no se suma dos veces. Una liquidación sin vales que
     * sumar no aparece.
     */
    public Map<Long, SumasDeLiquidacion> sumasPorLiquidacion(List<Long> liquidaciones) {
        Map<Long, SumasDeLiquidacion> sumas = new TreeMap<>();
        if (liquidaciones.isEmpty()) {
            return sumas;
        }
        jdbc.sql("""
                        SELECT t.liquidacion_id,
                               count(*) AS vales,
                               coalesce(sum(r.comision), 0) AS comision,
                               coalesce(sum(t.valor_neto), 0) AS valor_a_pagar,
                               coalesce(sum(r.iva), 0) AS retencion_iva,
                               coalesce(sum(r.renta), 0) AS retencion_renta
                        FROM transacciones_canonicas t
                        LEFT JOIN LATERAL (
                            SELECT sum(c.valor) FILTER (WHERE c.concepto = 'COMISION') AS comision,
                                   sum(c.valor) FILTER (WHERE c.concepto = 'IVA') AS iva,
                                   sum(c.valor) FILTER (WHERE c.concepto = 'RENTA') AS renta
                            FROM calculos c
                            WHERE c.transaccion_id = t.id AND c.vigente) r ON true
                        WHERE t.liquidacion_id IN (:liquidaciones) AND NOT t.es_rechazo AND t.estado <> 'ANULADA'
                        GROUP BY t.liquidacion_id
                        """).param("liquidaciones", liquidaciones).query(fila -> {
            sumas.put(
                    fila.getLong("liquidacion_id"),
                    new SumasDeLiquidacion(
                            fila.getInt("vales"),
                            fila.getBigDecimal("comision"),
                            fila.getBigDecimal("valor_a_pagar"),
                            fila.getBigDecimal("retencion_iva"),
                            fila.getBigDecimal("retencion_renta")));
        });
        return sumas;
    }
}
