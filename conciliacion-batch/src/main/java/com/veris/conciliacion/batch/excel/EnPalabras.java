package com.veris.conciliacion.batch.excel;

import java.util.Map;

/**
 * Los códigos internos con las mismas palabras que usa el panel, para los reportes en Excel del corte (AP-396). Las de
 * los estados son las de su {@code catalogo-de-estados.ts}: si cambian allí, se cambian aquí. Un código que no está se
 * escribe tal cual: mejor visible que oculto.
 */
public final class EnPalabras {

    private static final Map<String, String> ESTADOS_DEL_VALE = Map.of(
            "NORMALIZADA", "Leído, sin cruzar",
            "PROPUESTA_DEBIL", "Por confirmar",
            "NO_CUADRADA", "Con error",
            "PENDIENTE_LEGITIMA", "Pendiente legítimo",
            "CONCILIADA", "Conciliado",
            "SOBRANTE", "Sobrante",
            "EXPORTADA", "Exportado",
            "CONTABILIZADA", "Contabilizado",
            "RECHAZADA", "Rechazado por el liquidador",
            "ANULADA", "Anulado");

    private static final Map<String, String> ESTADOS_DE_LA_CORRIDA = Map.of(
            "EN_EJECUCION", "En proceso",
            "COMPLETADA", "Completada",
            "FALLIDA", "Falló",
            "CANCELADA", "Cancelada",
            "ANULADA", "Anulada");

    private static final Map<String, String> TIPOS_DE_CORRIDA = Map.of(
            "PREPARACION", "Preparación",
            "CONCILIACION", "Conciliación",
            "REPROCESO_ERRORES", "Reproceso");

    private static final Map<String, String> TIPOS_DE_ARCHIVO = Map.of(
            "LIQUIDACION", "Liquidación del liquidador",
            "PARTIDAS_ABIERTAS_ERP", "Cuentas por cobrar del ERP",
            "ESTADO_CUENTA", "Estado de cuenta del banco receptor");

    private EnPalabras() {}

    public static String estadoDelVale(String codigo) {
        return ESTADOS_DEL_VALE.getOrDefault(codigo, codigo);
    }

    public static String estadoDeLaCorrida(String codigo) {
        return ESTADOS_DE_LA_CORRIDA.getOrDefault(codigo, codigo);
    }

    public static String tipoDeCorrida(String codigo) {
        return TIPOS_DE_CORRIDA.getOrDefault(codigo, codigo);
    }

    public static String tipoDeArchivo(String codigo) {
        return TIPOS_DE_ARCHIVO.getOrDefault(codigo, codigo);
    }
}
