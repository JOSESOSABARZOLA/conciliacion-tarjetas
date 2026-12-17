package com.veris.conciliacion.batch.aplicacion.exportacion;

import com.veris.conciliacion.batch.aplicacion.auditoria.AuditoriaService;
import com.veris.conciliacion.batch.aplicacion.catalogos.CatalogoQueryService;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService.EtapasDelCorte;
import com.veris.conciliacion.batch.aplicacion.corte.CorteQueryService;
import com.veris.conciliacion.batch.aplicacion.corte.CorteQueryService.CorteDeBanco;
import com.veris.conciliacion.batch.aplicacion.exportacion.ExportacionNoValida.Motivo;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService.SumasDeLiquidacion;
import com.veris.conciliacion.batch.excel.HojaDePlantilla;
import com.veris.conciliacion.batch.persistencia.exportacion.PlantillaRepository;
import com.veris.conciliacion.batch.persistencia.exportacion.PlantillaRepository.ValePagadoFila;
import com.veris.conciliacion.core.canonical.Money;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * La plantilla que hoy la analista prepara a mano para el robot, ya llena (OPA-090; AP-403): un vale por fila, con las
 * mismas 13 columnas y las fuentes que indica su primera fila de títulos. Es una salida de apoyo: el cruce con las cuentas
 * por cobrar no la usa (DEC-063).
 *
 * <p>Sale con el corte preparado y el banco decidido, las mismas condiciones de la conciliación (AP-293), porque la fecha
 * de pago es la del estado de cuenta. No se guarda; la descarga queda en la auditoría.
 */
@Service
public class PlantillaService {

    private static final String TABLA = "cortes";
    private static final String DESCARGADO = "EXPORTABLE_DESCARGADO";

    private final CorteQueryService cortes;
    private final CatalogoQueryService catalogos;
    private final CorridaQueryService corridas;
    private final PlantillaRepository vales;
    private final AuditoriaService auditoria;

    public PlantillaService(
            CorteQueryService cortes,
            CatalogoQueryService catalogos,
            CorridaQueryService corridas,
            PlantillaRepository vales,
            AuditoriaService auditoria) {
        this.cortes = cortes;
        this.catalogos = catalogos;
        this.corridas = corridas;
        this.vales = vales;
        this.auditoria = auditoria;
    }

    /** La plantilla, lista para descargar. */
    public record Descarga(String nombre, byte[] contenido) {}

    /**
     * Genera la plantilla del corte y registra la descarga en la auditoría.
     *
     * @throws ExportacionNoValida si el corte no existe, tiene una corrida en curso, no está preparado, alguna
     *     liquidación espera una decisión frente al estado de cuenta o el banco todavía no pagó ninguna
     */
    @Transactional
    public Descarga generar(long corteId, long usuarioId) {
        CorteDeBanco corte = cortes.porId(corteId)
                .orElseThrow(() -> new ExportacionNoValida(Motivo.CORTE_INEXISTENTE, "No existe el corte " + corteId));
        comprobar(corteId);
        List<List<String>> filas =
                vales.valesPagados(corteId).stream().map(PlantillaService::fila).toList();
        if (filas.isEmpty()) {
            throw new ExportacionNoValida(
                    Motivo.BANCO_PENDIENTE,
                    "Ninguna liquidación del corte está pagada en el estado de cuenta: la plantilla solo lleva lo que el"
                            + " banco pagó");
        }
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        try {
            HojaDePlantilla.escribir(filas, salida);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        auditoria.registrar(
                usuarioId,
                DESCARGADO,
                TABLA,
                corteId,
                Map.of("reporte", "plantilla", "filas", String.valueOf(filas.size())));
        String banco = catalogos.codigoDeBanco(corte.bancoId()).orElse("liquidador");
        return new Descarga(
                "plantilla-" + banco + "-" + corte.fechaDesde() + "-a-" + corte.fechaHasta() + ".xlsx",
                salida.toByteArray());
    }

    private void comprobar(long corteId) {
        if (corridas.hayEnEjecucion(corteId)) {
            throw new ExportacionNoValida(
                    Motivo.CORRIDA_EN_CURSO, "El corte tiene una corrida en curso: espere a que termine");
        }
        EtapasDelCorte etapas = corridas.etapas(corteId);
        if (!etapas.preparada()) {
            throw new ExportacionNoValida(
                    Motivo.SIN_CORRIDA_COMPLETADA,
                    "El corte no está preparado o tiene archivos nuevos por preparar: prepárelo antes de descargar la"
                            + " plantilla");
        }
        if (!etapas.bancoListo()) {
            throw new ExportacionNoValida(
                    Motivo.BANCO_PENDIENTE,
                    etapas.liquidacionesPorDecidir()
                            + " liquidaciones del corte esperan una decisión frente al estado de cuenta: la plantilla se"
                            + " descarga después");
        }
    }

    /** Los valores de un vale, en el orden de las columnas de {@link HojaDePlantilla}. */
    private static List<String> fila(ValePagadoFila vale) {
        Optional<SumasDeLiquidacion> importes = importes(vale);
        String totalDelVale =
                importes.map(SumasDeLiquidacion::totalVale).map(Money::toString).orElse(null);
        return Arrays.asList(
                vale.lote(),
                vale.voucher(),
                vale.marca(),
                totalDelVale,
                vale.liquidacion5d(),
                enNumero(vale.fecha()),
                enNumero(vale.fechaPago()),
                // La autorización, bajo el título «COMISION» de la plantilla
                vale.autorizacion(),
                importes.map(SumasDeLiquidacion::depositoEsperado)
                        .map(Money::toString)
                        .orElse(null),
                importes.map(SumasDeLiquidacion::comision).map(Money::toString).orElse(null),
                importes.map(SumasDeLiquidacion::retencionIva)
                        .map(Money::toString)
                        .orElse(null),
                importes.map(SumasDeLiquidacion::retencionRenta)
                        .map(Money::toString)
                        .orElse(null),
                totalDelVale);
    }

    /** Los del motor, los mismos del libro de cuadre; vacío si a un vale le falta alguno. */
    private static Optional<SumasDeLiquidacion> importes(ValePagadoFila vale) {
        if (vale.valorPago() == null
                || vale.comision() == null
                || vale.retencionIva() == null
                || vale.retencionRenta() == null) {
            return Optional.empty();
        }
        return Optional.of(new SumasDeLiquidacion(
                1,
                Money.exacto(vale.comision()),
                Money.exacto(vale.valorPago()),
                Money.exacto(vale.retencionIva()),
                Money.exacto(vale.retencionRenta())));
    }

    /** {@code AAAAMMDD}, como viene en el archivo del liquidador. */
    private static String enNumero(LocalDate fecha) {
        return fecha == null ? null : fecha.format(DateTimeFormatter.BASIC_ISO_DATE);
    }
}
