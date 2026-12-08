package com.veris.conciliacion.api.web.corridas;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * Una corrida (OPA-014), con los términos de su ecuación (AP-192, cambio 4). Los importes son {@code Dinero}: texto con
 * dos decimales. {@code montos} y {@code pctCruce} van nulos si la corrida no terminó (AP-220), y
 * {@code transitoriaProyectada}, porque la cuenta transitoria todavía no se calcula (D-01).
 */
public record CorridaResponse(
        long id,
        String tipo,
        Long corridaOrigenId,
        String estado,
        String packVersion,
        String gitCommit,
        Long versionParametrosId,
        String parametrosHash,
        OffsetDateTime iniciadaAt,
        OffsetDateTime finalizadaAt,
        Resultados resultados,
        Montos montos,
        String pctCruce,
        String transitoriaProyectada,
        Desglose desglose,
        List<Insumo> insumos) {

    /**
     * Cada término de la ecuación de control en registros, el total declarado y si cuadra.
     *
     * @param esperandoBanco los vales de liquidaciones que el banco no pagó; cero en las corridas anteriores (AP-293)
     */
    public record Resultados(
            long conciliadas,
            long pendientesLegitimas,
            long erroresAbiertos,
            long sobrantes,
            long excluidos,
            long rechazadas,
            long propuestasDebiles,
            long esperandoBanco,
            long totalRegistros,
            String totalMonto,
            Diferencia diferencia,
            List<String> avisos,
            boolean ecuacionOk) {}

    /** Los términos de la ecuación de control en importe (AP-220). */
    public record Montos(
            String conciliadas,
            String pendientesLegitimas,
            String erroresAbiertos,
            String sobrantes,
            String excluidos,
            String rechazadas,
            String propuestasDebiles,
            String esperandoBanco) {}

    /** Lo declarado menos la suma de los términos: cero si cuadra. */
    public record Diferencia(long conteo, String monto) {}

    public record Desglose(String comision, String iva, String renta) {}

    public record Insumo(long archivoId, String nombre, String tipo, String hash, OffsetDateTime recibidoAt) {}
}
