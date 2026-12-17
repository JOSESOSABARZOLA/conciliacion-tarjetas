package com.veris.conciliacion.batch.persistencia.ingesta;

import com.veris.conciliacion.batch.persistencia.compartido.ListaDeIds;
import java.math.BigDecimal;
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
 * {@code partidas_abiertas_erp}, con JDBC y por lotes (DEC-031; BACKEND_COMPONENT_DESIGN §5): inserta la carga del
 * reporte de BC y cambia qué carga es la vigente. Lo usa solo el servicio de ingesta, su dueño (R-06).
 */
@Repository
public class PartidaAbiertaErpRepository {

    /**
     * La columna del modelo de cada campo canónico del reporte (DATA_DICTIONARY_REVIEW §6). La fecha de vencimiento es
     * la misma fecha de registro: el reporte trae una sola (VERIS: acta §2). {@code medio_pago} sigue
     * {@code POR_CONFIRMAR} y no se calcula.
     */
    public static final Map<String, String> COLUMNAS = Map.ofEntries(
            Map.entry("lote", "lote"),
            Map.entry("voucher", "voucher"),
            Map.entry("autorizacion", "autorizacion"),
            Map.entry("asiento", "asiento_erp"),
            Map.entry("perfil", "perfil_contable"),
            Map.entry("moneda", "moneda"),
            Map.entry("valor_total", "valor"),
            Map.entry("fecha_registro", "fecha"),
            Map.entry("departamento", "departamento"),
            Map.entry("texto_transaccion", "texto_transaccion"),
            Map.entry("marca", "marca"),
            Map.entry("cuenta_liquidador_ruc", "cuenta_ruc_liquidador"),
            Map.entry("forma_pago", "forma_pago"),
            Map.entry("caja_origen", "aprobado_caja"),
            Map.entry("documento", "documento_factura"));

    /**
     * Una partida lista para insertar.
     *
     * @param columnas los valores por columna del modelo ({@link #COLUMNAS})
     * @param identidadUnica si su identidad no se repite en la carga: solo esas entran en el cruce (DEC-006 p. 2)
     */
    public record PartidaNueva(
            long archivoId,
            int nroLinea,
            Map<String, Object> columnas,
            String identidadHash,
            String identidadRegla,
            boolean identidadUnica,
            String raw,
            String valoresOriginales) {}

    /**
     * Una cuenta por cobrar de una carga, con lo que necesita el cruce.
     *
     * @param llaves sus valores por la llave del vale con que se comparan ({@link #LLAVES})
     * @param identidadUnica si su identidad no se repite en la carga
     */
    public record PartidaFila(
            long id, String identidadHash, Map<String, String> llaves, BigDecimal valor, boolean identidadUnica) {}

    /**
     * Con qué se compara cada llave del vale en la cuenta por cobrar, leído como texto (DOC-013 §3.2.3): las llaves de
     * texto, tal cual; el total del vale, con el importe de la cuenta por cobrar, siempre con dos decimales; y la fecha
     * del vale, con la fecha de registro, que en el reporte es la de vencimiento (VERIS: acta §2).
     */
    public static final Map<String, String> LLAVES = llaves();

    private static Map<String, String> llaves() {
        Map<String, String> llaves = new LinkedHashMap<>();
        llaves.put("lote", "lote");
        llaves.put("voucher", "voucher");
        llaves.put("autorizacion", "autorizacion");
        llaves.put("referencia", "referencia");
        llaves.put("valor_total", "CAST(valor AS text)");
        llaves.put("fecha_vale", "to_char(fecha, 'YYYY-MM-DD')");
        return Collections.unmodifiableMap(llaves);
    }

    /** Lo que quedó de una carga en la base. */
    public record ResumenDeCarga(int partidas, int noUnicas, BigDecimal monto) {}

    private static final String INSERTAR = """
            INSERT INTO partidas_abiertas_erp (
                archivo_id, nro_linea, lote, autorizacion, voucher, fecha, valor, asiento_erp, perfil_contable, moneda,
                fecha_vencimiento, departamento, texto_transaccion, marca, cuenta_ruc_liquidador, forma_pago,
                aprobado_caja, documento_factura, valores_originales, identidad_hash, identidad_regla, identidad_unica,
                vigente, raw)
            VALUES (
                :archivo_id, :nro_linea, :lote, :autorizacion, :voucher, :fecha, :valor, :asiento_erp, :perfil_contable,
                :moneda, :fecha, :departamento, :texto_transaccion, :marca, :cuenta_ruc_liquidador, :forma_pago,
                :aprobado_caja, :documento_factura, CAST(:valores_originales AS jsonb), :identidad_hash,
                :identidad_regla, :identidad_unica, false, CAST(:raw AS jsonb))
            ON CONFLICT (archivo_id, nro_linea) DO NOTHING
            """;

    private final NamedParameterJdbcTemplate plantilla;
    private final JdbcClient jdbc;

    public PartidaAbiertaErpRepository(NamedParameterJdbcTemplate plantilla, JdbcClient jdbc) {
        this.plantilla = plantilla;
        this.jdbc = jdbc;
    }

    /**
     * Inserta un bloque de partidas, todavía no vigentes (TRX-12). Una línea ya insertada no se duplica
     * ({@code ux_pax_linea}): reintentar la carga no cambia lo que ya entró.
     *
     * @return cuántas se insertaron
     */
    public int insertar(List<PartidaNueva> partidas) {
        SqlParameterSource[] lote =
                partidas.stream().map(PartidaAbiertaErpRepository::parametros).toArray(SqlParameterSource[]::new);
        // Se cuenta antes y después, y no con lo que devuelve el lote: con el lote reescrito (OPT-04 (a)) el
        // controlador devuelve SUCCESS_NO_INFO (-2) por sentencia, y ON CONFLICT DO NOTHING no dice cuáles entraron
        Set<Long> archivos = partidas.stream().map(PartidaNueva::archivoId).collect(Collectors.toSet());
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
                "SELECT count(*) FROM partidas_abiertas_erp WHERE archivo_id IN (:archivos)",
                new MapSqlParameterSource("archivos", archivos),
                Long.class);
        return filas == null ? 0 : filas;
    }

    /**
     * Esta carga pasa a ser la vigente y las demás dejan de serlo, en la transacción que la cierra (TRX-12).
     *
     * @return cuántas partidas de otras cargas se retiraron
     */
    public int hacerVigente(long archivoId) {
        int retiradas = jdbc.sql(
                        "UPDATE partidas_abiertas_erp SET vigente = false WHERE vigente AND archivo_id <> :archivo")
                .param("archivo", archivoId)
                .update();
        jdbc.sql("UPDATE partidas_abiertas_erp SET vigente = true WHERE archivo_id = :archivo AND NOT vigente")
                .param("archivo", archivoId)
                .update();
        return retiradas;
    }

    /**
     * Las partidas de una carga anulada dejan de ser vigentes (AP-321). Si era la vigente, no queda ninguna: la anterior
     * no vuelve.
     *
     * @return cuántas se retiraron
     */
    public int retirar(long archivoId) {
        return jdbc.sql("UPDATE partidas_abiertas_erp SET vigente = false WHERE archivo_id = :archivo AND vigente")
                .param("archivo", archivoId)
                .update();
    }

    /**
     * Las partidas de una carga: las que pueden entrar en el cruce de la corrida que la selló, sea o no la vigente hoy
     * (DEC-006 p. 4). Las de identidad repetida también salen, marcadas: son candidatas, pero no se cruzan solas
     * (DEC-006 p. 2; HU-021).
     */
    public List<PartidaFila> deLaCarga(long archivoId) {
        StringBuilder columnas = new StringBuilder();
        LLAVES.forEach((llave, expresion) ->
                columnas.append(", ").append(expresion).append(" AS llave_").append(llave));
        return jdbc.sql("SELECT id, identidad_hash, identidad_unica, valor" + columnas
                        + " FROM partidas_abiertas_erp WHERE archivo_id = :archivo ORDER BY id")
                .param("archivo", archivoId)
                .query((fila, n) -> {
                    Map<String, String> llaves = new HashMap<>();
                    for (String llave : LLAVES.keySet()) {
                        llaves.put(llave, fila.getString("llave_" + llave));
                    }
                    return new PartidaFila(
                            fila.getLong("id"),
                            fila.getString("identidad_hash"),
                            llaves,
                            fila.getBigDecimal("valor"),
                            fila.getBoolean("identidad_unica"));
                })
                .list();
    }

    /**
     * Lo que el archivo al ERP necesita de una cuenta por cobrar: sus llaves como están en BC, con los ceros a la
     * izquierda que traía (AP-188), su asiento y su cuenta; y su fecha, para el Excel de lo conciliado (AP-402).
     */
    public record PartidaExportable(
            long id, String lote, String voucher, String asiento, String cuenta, LocalDate fecha) {}

    public List<PartidaExportable> paraExportar(List<Long> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("""
                        SELECT id, coalesce(valores_originales->>'lote', lote) AS lote,
                               coalesce(valores_originales->>'voucher', voucher) AS voucher,
                               asiento_erp, cuenta_ruc_liquidador, fecha
                        FROM partidas_abiertas_erp WHERE id = ANY(CAST(:ids AS bigint[])) ORDER BY id
                        """)
                .param("ids", ListaDeIds.comoArreglo(ids))
                .query((fila, n) -> new PartidaExportable(
                        fila.getLong("id"),
                        fila.getString("lote"),
                        fila.getString("voucher"),
                        fila.getString("asiento_erp"),
                        fila.getString("cuenta_ruc_liquidador"),
                        fila.getObject("fecha", LocalDate.class)))
                .list();
    }

    /**
     * Lo que hace falta para conciliar una partida en varias líneas (AP-364): la identidad, el valor, si la identidad es
     * única en su carga y si la línea es del reporte vigente.
     */
    public record LineaDeCobroFila(
            long id, String identidadHash, BigDecimal valor, boolean identidadUnica, boolean vigente) {}

    public List<LineaDeCobroFila> lineasDeCobro(List<Long> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("""
                        SELECT id, identidad_hash, valor, identidad_unica, vigente
                        FROM partidas_abiertas_erp WHERE id = ANY(CAST(:ids AS bigint[])) ORDER BY id
                        """)
                .param("ids", ListaDeIds.comoArreglo(ids))
                .query((fila, n) -> new LineaDeCobroFila(
                        fila.getLong("id"),
                        fila.getString("identidad_hash"),
                        fila.getBigDecimal("valor"),
                        fila.getBoolean("identidad_unica"),
                        fila.getBoolean("vigente")))
                .list();
    }

    /** El valor de unas cuentas por cobrar, por su id. */
    public Map<Long, BigDecimal> valores(List<Long> ids) {
        Map<Long, BigDecimal> valores = new HashMap<>();
        if (ids.isEmpty()) {
            return valores;
        }
        jdbc.sql("SELECT id, valor FROM partidas_abiertas_erp WHERE id = ANY(CAST(:ids AS bigint[]))")
                .param("ids", ListaDeIds.comoArreglo(ids))
                .query(fila -> {
                    valores.put(fila.getLong("id"), fila.getBigDecimal("valor"));
                });
        return valores;
    }

    public ResumenDeCarga resumen(long archivoId) {
        return jdbc.sql("""
                        SELECT count(*) AS partidas, count(*) FILTER (WHERE NOT identidad_unica) AS no_unicas,
                               coalesce(sum(valor), 0) AS monto
                        FROM partidas_abiertas_erp WHERE archivo_id = :archivo
                        """)
                .param("archivo", archivoId)
                .query((fila, n) -> new ResumenDeCarga(
                        fila.getInt("partidas"), fila.getInt("no_unicas"), fila.getBigDecimal("monto")))
                .single();
    }

    private static SqlParameterSource parametros(PartidaNueva partida) {
        Map<String, Object> valores = new TreeMap<>();
        COLUMNAS.values()
                .forEach(columna -> valores.put(columna, partida.columnas().get(columna)));
        valores.put("archivo_id", partida.archivoId());
        valores.put("nro_linea", partida.nroLinea());
        valores.put("identidad_hash", partida.identidadHash());
        valores.put("identidad_regla", partida.identidadRegla());
        valores.put("identidad_unica", partida.identidadUnica());
        valores.put("raw", partida.raw());
        valores.put("valores_originales", partida.valoresOriginales());
        return new MapSqlParameterSource(valores);
    }
}
