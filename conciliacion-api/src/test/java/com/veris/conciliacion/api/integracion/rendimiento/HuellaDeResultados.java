package com.veris.conciliacion.api.integracion.rendimiento;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * La huella canónica de los resultados de unos cortes (REG-01; documento 23 de rendimiento, §2): lo que el motor dejó
 * en la base, por clave natural, sin ids generados, sin fechas ni horas de ejecución y sin rutas. Dos ejecuciones del
 * mismo escenario sobre el mismo código dan la misma huella; una optimización que no cambia los resultados, también.
 *
 * <p>Cada sección lleva sus líneas ordenadas, así que el orden en que el motor escribió las filas no cuenta. Las claves
 * naturales: el archivo por su nombre y el de su archivo padre; el vale por su corte, su archivo y su línea; la
 * partida por su archivo y su línea. Solo lee: no cambia nada.
 */
final class HuellaDeResultados {

    /** Lo que ya había en la base antes del escenario: lo que tenga un id mayor es del escenario. */
    record Antes(long archivo, long auditoria) {

        static Antes de(JdbcTemplate jdbc) {
            return new Antes(
                    jdbc.queryForObject("SELECT coalesce(max(id), 0) FROM archivos_ingestados", Long.class),
                    jdbc.queryForObject("SELECT coalesce(max(id), 0) FROM auditoria", Long.class));
        }
    }

    private static final String ARCHIVO = "coalesce(p.nombre_original || '/', '') || a.nombre_original";

    private final JdbcTemplate jdbc;
    private final Antes antes;
    private final Long[] cortes;
    private final List<String> lineas = new ArrayList<>();

    private HuellaDeResultados(JdbcTemplate jdbc, Antes antes, List<Long> cortes) {
        this.jdbc = jdbc;
        this.antes = antes;
        this.cortes = cortes.toArray(Long[]::new);
    }

    /** Las líneas de la huella de los cortes, sección a sección. */
    static List<String> de(JdbcTemplate jdbc, Antes antes, List<Long> cortes) {
        HuellaDeResultados huella = new HuellaDeResultados(jdbc, antes, cortes);
        huella.archivos();
        huella.cortes();
        huella.liquidaciones();
        huella.vales();
        huella.partidasDelReporte();
        huella.partidasDelEstadoDeCuenta();
        huella.crucesBancarios();
        huella.corridas();
        huella.resumen();
        huella.exportaciones();
        huella.auditoria();
        return List.copyOf(huella.lineas);
    }

    /** El SHA-256 de las líneas, para comparar de un vistazo. */
    static String resumen(List<String> lineas) {
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            for (String linea : lineas) {
                sha.update(linea.getBytes(StandardCharsets.UTF_8));
                sha.update((byte) '\n');
            }
            return HexFormat.of().formatHex(sha.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Lo que cambia del lado A al lado B, sección a sección: cuántas líneas hay solo en cada lado y cuáles. Cada sección
     * se compara como un conjunto, así que una línea de más no desplaza a las demás. Vacía si las huellas son iguales.
     */
    static List<String> diferencias(List<String> ladoA, List<String> ladoB) {
        Map<String, List<String>> a = porSeccion(ladoA);
        Map<String, List<String>> b = porSeccion(ladoB);
        Set<String> secciones = new LinkedHashSet<>(a.keySet());
        secciones.addAll(b.keySet());
        List<String> informe = new ArrayList<>();
        for (String seccion : secciones) {
            List<String> soloEnA = resta(a.getOrDefault(seccion, List.of()), b.getOrDefault(seccion, List.of()));
            List<String> soloEnB = resta(b.getOrDefault(seccion, List.of()), a.getOrDefault(seccion, List.of()));
            if (soloEnA.isEmpty() && soloEnB.isEmpty()) {
                continue;
            }
            informe.add("## %s: solo en el lado A, %d; solo en el lado B, %d"
                    .formatted(seccion, soloEnA.size(), soloEnB.size()));
            soloEnA.forEach(linea -> informe.add("A  " + linea));
            soloEnB.forEach(linea -> informe.add("B  " + linea));
        }
        return informe;
    }

    /** Las líneas de cada sección, por el nombre de la sección sin su cuenta. */
    private static Map<String, List<String>> porSeccion(List<String> huella) {
        Map<String, List<String>> secciones = new LinkedHashMap<>();
        List<String> actual = new ArrayList<>();
        for (String linea : huella) {
            if (linea.startsWith("## ")) {
                actual = new ArrayList<>();
                secciones.put(linea.substring(3).replaceFirst(" \\(\\d+\\)$", ""), actual);
            } else {
                actual.add(linea);
            }
        }
        return secciones;
    }

    /** Las líneas de uno que no están en el otro, contando las repetidas. */
    private static List<String> resta(List<String> uno, List<String> otro) {
        Map<String, Integer> quedan = new HashMap<>();
        otro.forEach(linea -> quedan.merge(linea, 1, Integer::sum));
        List<String> resto = new ArrayList<>();
        for (String linea : uno) {
            if (quedan.getOrDefault(linea, 0) > 0) {
                quedan.merge(linea, -1, Integer::sum);
            } else {
                resto.add(linea);
            }
        }
        return resto;
    }

    private void archivos() {
        seccion(
                "archivos",
                "SELECT a.tipo, " + ARCHIVO + " AS archivo, a.estado, a.total_registros, a.total_monto,"
                        + " a.metadatos -> 'registros' AS registros, b.codigo AS banco"
                        + " FROM archivos_ingestados a LEFT JOIN archivos_ingestados p ON p.id = a.archivo_padre_id"
                        + " LEFT JOIN bancos b ON b.id = a.banco_id WHERE a.id > ?",
                antes.archivo());
    }

    private void cortes() {
        seccion(
                "cortes",
                "SELECT b.codigo AS banco, k.fecha_desde, k.fecha_hasta, k.estado FROM cortes k"
                        + " JOIN bancos b ON b.id = k.banco_id WHERE k.id = ANY(?)",
                (Object) cortes);
    }

    private void liquidaciones() {
        seccion(
                "liquidaciones",
                "SELECT k.fecha_hasta AS corte, l.numero_liquidacion, l.numero_liquidacion_5d, l.codigo_establecimiento,"
                        + " l.marca, l.fecha_corte, l.fecha_pago_teorica, l.fecha_pago_real, l.total_bruto,"
                        + " l.total_comision, l.total_iva, l.total_renta, l.total_neto, l.estado"
                        + " FROM liquidaciones l JOIN cortes k ON k.id = l.corte_id WHERE l.corte_id = ANY(?)",
                (Object) cortes);
    }

    /** Cada vale con su cálculo, su cruce con la cuenta por cobrar, sus errores, su sobrante y su exportación. */
    private void vales() {
        seccion(
                "vales",
                "SELECT k.fecha_hasta AS corte, " + ARCHIVO + " AS archivo, t.nro_linea, t.lote, t.referencia,"
                        + " t.autorizacion, t.voucher, t.numero_liquidacion, t.fecha_transaccion, t.valor_bruto,"
                        + " t.valor_neto, t.sede, t.marca, t.marca_reclasificada, rb.codigo AS banco_reclasificado,"
                        + " t.estado, t.es_rechazo, t.causal_rechazo,"
                        + " (SELECT string_agg(c.concepto || '=' || c.valor, ',' ORDER BY c.concepto, c.valor)"
                        + "    FROM calculos c WHERE c.transaccion_id = t.id AND c.vigente) AS calculos,"
                        + " (SELECT string_agg(x, ',' ORDER BY x) FROM (SELECT m.tipo || ':'"
                        + "      || coalesce(m.regla_aplicada, '') || ':' || m.estado || ':'"
                        + "      || coalesce(m.diferencia_valor::text, '') || ':' || m.varias_lineas || ':'"
                        + "      || pa.nombre_original || '#' || pe.nro_linea AS x"
                        + "    FROM matches m JOIN partidas_abiertas_erp pe ON pe.id = m.partida_erp_id"
                        + "    JOIN archivos_ingestados pa ON pa.id = pe.archivo_id WHERE m.transaccion_id = t.id) c) AS cruces,"
                        + " (SELECT string_agg(x, ',' ORDER BY x) FROM (SELECT e.motivo || ':' || e.estado || ':' || e.origen"
                        + "      || ':' || e.intentos_reproceso || ':' || coalesce(jsonb_array_length(e.candidatos), 0) AS x"
                        + "    FROM errores_conciliacion e WHERE e.transaccion_id = t.id) e) AS errores,"
                        + " (SELECT string_agg(x, ',' ORDER BY x) FROM (SELECT s.estado || ':' || s.valor AS x"
                        + "    FROM sobrantes s WHERE s.transaccion_id = t.id) s) AS sobrantes,"
                        + " (SELECT string_agg(x, ',' ORDER BY x) FROM (SELECT d.nro_linea || ':' || d.anulada AS x"
                        + "    FROM exportacion_detalle d WHERE d.transaccion_id = t.id) d) AS exportado"
                        + " FROM transacciones_canonicas t JOIN cortes k ON k.id = t.corte_id"
                        + " JOIN archivos_ingestados a ON a.id = t.archivo_id"
                        + " LEFT JOIN archivos_ingestados p ON p.id = a.archivo_padre_id"
                        + " LEFT JOIN bancos rb ON rb.id = t.banco_reclasificado_id WHERE t.corte_id = ANY(?)",
                (Object) cortes);
    }

    private void partidasDelReporte() {
        seccion(
                "partidas del reporte",
                "SELECT " + ARCHIVO + " AS archivo, pe.nro_linea, pe.lote, pe.referencia, pe.autorizacion, pe.voucher,"
                        + " pe.fecha, pe.valor, pe.sede, pe.asiento_erp, pe.perfil_contable, pe.marca,"
                        + " pe.excluida_por_perfil, pe.identidad_regla, pe.identidad_unica, pe.vigente"
                        + " FROM partidas_abiertas_erp pe JOIN archivos_ingestados a ON a.id = pe.archivo_id"
                        + " LEFT JOIN archivos_ingestados p ON p.id = a.archivo_padre_id WHERE a.id > ?",
                antes.archivo());
    }

    private void partidasDelEstadoDeCuenta() {
        seccion(
                "partidas del estado de cuenta",
                "SELECT " + ARCHIVO + " AS archivo, pc.nro_linea, pc.fecha, pc.tipo, pc.valor, pc.concepto,"
                        + " pc.liquidacion_5d, pc.clasificacion, pc.estado_conciliacion"
                        + " FROM partidas_estado_cuenta pc JOIN archivos_ingestados a ON a.id = pc.archivo_id"
                        + " LEFT JOIN archivos_ingestados p ON p.id = a.archivo_padre_id WHERE a.id > ?",
                antes.archivo());
    }

    /** Cada cruce con el banco, con sus liquidaciones y sus movimientos por clave natural. */
    private void crucesBancarios() {
        seccion(
                "cruces bancarios",
                "SELECT cb.naturaleza, cb.tipo, cb.regla_aplicada, cb.estado, cb.importe_liquidaciones,"
                        + " cb.importe_movimientos, cb.diferencia,"
                        + " (SELECT string_agg(x, ',' ORDER BY x) FROM (SELECT l.numero_liquidacion || ':' || cl.naturaleza"
                        + "      || ':' || cl.estado || ':' || coalesce(cl.importe_aplicado::text, '') AS x"
                        + "    FROM cruce_bancario_liquidaciones cl JOIN liquidaciones l ON l.id = cl.liquidacion_id"
                        + "    WHERE cl.cruce_bancario_id = cb.id) l) AS liquidaciones,"
                        + " (SELECT string_agg(x, ',' ORDER BY x) FROM (SELECT pa.nombre_original || '#' || pc.nro_linea"
                        + "      || ':' || cp.naturaleza || ':' || cp.estado || ':' || coalesce(cp.importe_aplicado::text, '') AS x"
                        + "    FROM cruce_bancario_partidas cp JOIN partidas_estado_cuenta pc ON pc.id = cp.partida_estado_cuenta_id"
                        + "    JOIN archivos_ingestados pa ON pa.id = pc.archivo_id WHERE cp.cruce_bancario_id = cb.id) p) AS movimientos"
                        + " FROM cruces_bancarios cb WHERE EXISTS (SELECT 1 FROM cruce_bancario_liquidaciones cl"
                        + "   JOIN liquidaciones l ON l.id = cl.liquidacion_id"
                        + "   WHERE cl.cruce_bancario_id = cb.id AND l.corte_id = ANY(?))",
                (Object) cortes);
    }

    /** Las corridas de cada corte en el orden en que se lanzaron, con su número de orden en lugar del id. */
    private void corridas() {
        seccion(
                "corridas",
                "SELECT k.fecha_hasta AS corte, row_number() OVER (PARTITION BY c.corte_id ORDER BY c.id) AS orden,"
                        + " c.tipo, c.estado, c.pack_version, c.resultados"
                        + " FROM corridas c JOIN cortes k ON k.id = c.corte_id WHERE c.corte_id = ANY(?)",
                (Object) cortes);
    }

    /** Conteos y sumas por estado del vale y por motivo y estado del error, por corte. */
    private void resumen() {
        seccion(
                "vales por estado",
                "SELECT k.fecha_hasta AS corte, t.estado, count(*) AS vales, sum(t.valor_bruto) AS importe"
                        + " FROM transacciones_canonicas t JOIN cortes k ON k.id = t.corte_id"
                        + " WHERE t.corte_id = ANY(?) GROUP BY k.fecha_hasta, t.estado",
                (Object) cortes);
        seccion(
                "errores por motivo",
                "SELECT k.fecha_hasta AS corte, e.motivo, e.estado, count(*) AS errores, sum(t.valor_bruto) AS importe"
                        + " FROM errores_conciliacion e JOIN cortes k ON k.id = e.corte_id"
                        + " JOIN transacciones_canonicas t ON t.id = e.transaccion_id"
                        + " WHERE e.corte_id = ANY(?) GROUP BY k.fecha_hasta, e.motivo, e.estado",
                (Object) cortes);
        seccion(
                "cruces por regla",
                "SELECT k.fecha_hasta AS corte, m.tipo, m.regla_aplicada, m.estado, count(*) AS cruces"
                        + " FROM matches m JOIN transacciones_canonicas t ON t.id = m.transaccion_id"
                        + " JOIN cortes k ON k.id = t.corte_id WHERE t.corte_id = ANY(?)"
                        + " GROUP BY k.fecha_hasta, m.tipo, m.regla_aplicada, m.estado",
                (Object) cortes);
    }

    /** Los archivos para el ERP y cada línea tal como se escribió. */
    private void exportaciones() {
        seccion(
                "exportaciones",
                "SELECT k.fecha_hasta AS corte, x.plantilla, x.fecha_contable, x.total_lineas, x.total_valor,"
                        + " x.estado, x.hash_sha256 FROM exportaciones_erp x JOIN cortes k ON k.id = x.corte_id"
                        + " WHERE x.corte_id = ANY(?)",
                (Object) cortes);
        seccion(
                "lineas exportadas",
                "SELECT k.fecha_hasta AS corte, x.plantilla, d.nro_linea, d.anulada, d.contenido"
                        + " FROM exportacion_detalle d JOIN exportaciones_erp x ON x.id = d.exportacion_id"
                        + " JOIN cortes k ON k.id = x.corte_id WHERE x.corte_id = ANY(?)",
                (Object) cortes);
    }

    /** Cuántos eventos de auditoría dejó el escenario, por acción y tabla. */
    private void auditoria() {
        seccion(
                "auditoria",
                "SELECT accion, tabla, count(*) AS eventos FROM auditoria WHERE id > ? GROUP BY accion, tabla",
                antes.auditoria());
    }

    private void seccion(String nombre, String sql, Object... argumentos) {
        List<String> filas = new ArrayList<>();
        for (Map<String, Object> fila : jdbc.queryForList(sql, argumentos)) {
            filas.add(fila.entrySet().stream()
                    .map(campo -> campo.getKey() + "=" + campo.getValue())
                    .collect(Collectors.joining(" | ")));
        }
        filas.sort(null);
        lineas.add("## " + nombre + " (" + filas.size() + ")");
        lineas.addAll(filas);
    }
}
