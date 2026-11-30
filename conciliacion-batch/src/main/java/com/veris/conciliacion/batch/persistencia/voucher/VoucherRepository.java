package com.veris.conciliacion.batch.persistencia.voucher;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * {@code transacciones_canonicas}, con JDBC y por lotes (DEC-031). Solo inserta vouchers {@code NORMALIZADA}: su
 * estado lo cambia después {@code EstadoVoucherService}, el único que puede (COMPONENT_CATALOG §5).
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
            String hashLinea,
            String raw,
            String valoresOriginales) {}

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
                'NORMALIZADA', false, :hash_linea, CAST(:raw AS jsonb), CAST(:valores_originales AS jsonb))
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
        int insertados = 0;
        for (int filas : plantilla.batchUpdate(INSERTAR, lote)) {
            insertados += Math.max(filas, 0);
        }
        return insertados;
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
        valores.put("hash_linea", voucher.hashLinea());
        valores.put("raw", voucher.raw());
        valores.put("valores_originales", voucher.valoresOriginales());
        return new MapSqlParameterSource(valores);
    }
}
