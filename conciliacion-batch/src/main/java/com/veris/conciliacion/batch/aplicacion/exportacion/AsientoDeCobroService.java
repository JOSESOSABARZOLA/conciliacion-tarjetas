package com.veris.conciliacion.batch.aplicacion.exportacion;

import com.veris.conciliacion.batch.aplicacion.auditoria.AuditoriaService;
import com.veris.conciliacion.batch.aplicacion.catalogos.CatalogoQueryService;
import com.veris.conciliacion.batch.aplicacion.corte.CorteQueryService;
import com.veris.conciliacion.batch.aplicacion.corte.CorteQueryService.CorteDeBanco;
import com.veris.conciliacion.batch.aplicacion.exportacion.ExportacionNoValida.Motivo;
import com.veris.conciliacion.batch.aplicacion.parametros.BankPackQueryService;
import com.veris.conciliacion.batch.excel.HojaDeAsiento;
import com.veris.conciliacion.batch.persistencia.exportacion.AsientoDeCobroRepository;
import com.veris.conciliacion.batch.persistencia.exportacion.AsientoDeCobroRepository.PagoFila;
import com.veris.conciliacion.batch.persistencia.exportacion.AsientoDeCobroRepository.SumasFila;
import com.veris.conciliacion.batch.persistencia.exportacion.AsientoDeCobroRepository.Vales;
import com.veris.conciliacion.core.canonical.Money;
import com.veris.conciliacion.core.exporterp.AsientoDeCobro;
import com.veris.conciliacion.core.exporterp.AsientoDeCobro.Linea;
import com.veris.conciliacion.core.puertos.Reloj;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * El asiento con que se registra el cobro de un corte, en la plantilla de la analista (OPA-092; AP-494): los pagos
 * confirmados del estado de cuenta y la comisión del liquidador, al débito; los vales que pagó el banco, conciliados o
 * no con las cuentas por cobrar, al crédito. Sale cuando salen los archivos de Funciones AX, no se guarda y la descarga
 * queda en la auditoría. Si no cuadra, el archivo sale y lo dice.
 *
 * <p>La comisión es el total «Suma de EUT8VL» de la hoja del estado de cuenta del libro de cuadre (AP-495). Las
 * retenciones de IVA y de renta no van en ninguna línea: el banco ya las descontó de su pago, así que un corte que las
 * trae no cuadra por ese valor, y el resumen las muestra.
 */
@Service
public class AsientoDeCobroService {

    private static final Logger LOG = LoggerFactory.getLogger(AsientoDeCobroService.class);

    private static final String TABLA = "cortes";
    private static final String DESCARGADO = "EXPORTABLE_DESCARGADO";
    private static final String NO_CUADRA = "NO CUADRA";

    private final ArchivosDeRechazadosService archivos;
    private final AsientoDeCobroRepository repositorio;
    private final CorteQueryService cortes;
    private final CatalogoQueryService catalogos;
    private final BankPackQueryService packs;
    private final AuditoriaService auditoria;
    private final Reloj reloj;

    public AsientoDeCobroService(
            ArchivosDeRechazadosService archivos,
            AsientoDeCobroRepository repositorio,
            CorteQueryService cortes,
            CatalogoQueryService catalogos,
            BankPackQueryService packs,
            AuditoriaService auditoria,
            Reloj reloj) {
        this.archivos = archivos;
        this.repositorio = repositorio;
        this.cortes = cortes;
        this.catalogos = catalogos;
        this.packs = packs;
        this.auditoria = auditoria;
        this.reloj = reloj;
    }

    /** El asiento, listo para descargar. */
    public record Descarga(String nombre, byte[] contenido) {}

    /** Los importes del asiento y si sus dos lados suman lo mismo. */
    private record Importes(Money banco, Money comision, Money conciliados, Money sinConciliar) {

        private Money debito() {
            return banco.mas(comision);
        }

        private Money credito() {
            return conciliados.mas(sinConciliar);
        }

        private Money diferencia() {
            return debito().menos(credito());
        }

        private boolean cuadra() {
            return diferencia().esCero();
        }
    }

    /**
     * Genera el asiento del corte y registra la descarga en la auditoría.
     *
     * @throws ExportacionNoValida si el corte no existe, su última corrida no es una conciliación terminada bien, tiene
     *     cruces por decidir, el pack del liquidador no da las cuentas del asiento o el corte no tiene pagos confirmados
     */
    @Transactional
    public Descarga generar(long corteId, long usuarioId) {
        CorteDeBanco corte = cortes.porId(corteId)
                .orElseThrow(() -> new ExportacionNoValida(Motivo.CORTE_INEXISTENTE, "No existe el corte " + corteId));
        long corridaId = archivos.corridaLista(corteId);
        AsientoDeCobro plantilla = catalogos
                .codigoDeBanco(corte.bancoId())
                .flatMap(packs::packDe)
                .flatMap(pack -> pack.pack().asientoDeCobro())
                .orElseThrow(() -> new ExportacionNoValida(
                        Motivo.SIN_PACK, "El pack del liquidador no da las cuentas del asiento de cobro"));
        List<PagoFila> pagos = repositorio.pagosConfirmados(corteId);
        SumasFila sumas = repositorio.sumas(corteId);
        if (pagos.isEmpty() || sumas.fechaMaxima() == null) {
            throw new ExportacionNoValida(
                    Motivo.BANCO_PENDIENTE,
                    "El corte no tiene pagos confirmados en el estado de cuenta: el asiento solo lleva lo que el banco"
                            + " pagó");
        }
        Importes importes = new Importes(
                pagos.stream().map(pago -> Money.exacto(pago.monto())).reduce(Money.CERO, Money::mas),
                Money.exacto(sumas.comision()),
                Money.exacto(sumas.conciliados().monto()),
                Money.exacto(sumas.sinConciliar().monto()));
        if (!importes.cuadra()) {
            LOG.error(
                    "ALERTA: el asiento de cobro de la corrida {} no cuadra. Débito {}, crédito {}",
                    corridaId,
                    importes.debito(),
                    importes.credito());
        }

        String nombre = "Asiento_Cobro_" + corridaId;
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        try {
            HojaDeAsiento.escribir(
                    lineas(plantilla, pagos, sumas.fechaMaxima(), importes),
                    totales(importes),
                    resumen(corte, corridaId, pagos.size(), sumas, importes),
                    salida);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        auditoria.registrar(
                usuarioId,
                DESCARGADO,
                TABLA,
                corteId,
                Map.of(
                        "reporte",
                        nombre,
                        "corrida_id",
                        String.valueOf(corridaId),
                        "pagos",
                        String.valueOf(pagos.size()),
                        "controles",
                        importes.cuadra() ? "cuadran" : "no cuadran"));
        return new Descarga(nombre + ".xlsx", salida.toByteArray());
    }

    private List<List<String>> lineas(
            AsientoDeCobro plantilla, List<PagoFila> pagos, LocalDate fechaDelVale, Importes importes) {
        String hoy = reloj.ahora().atZone(Reloj.ZONA_NEGOCIO).toLocalDate().toString();
        String texto = plantilla.textoAl(fechaDelVale);
        String contrapartida = plantilla.tipoDeContrapartida();
        List<List<String>> lineas = new ArrayList<>();
        for (PagoFila pago : pagos) {
            String monto = Money.exacto(pago.monto()).toString();
            lineas.add(linea(texto, hoy, plantilla.banco(), contrapartida, monto, null, pago.documento()));
        }
        String comision = importes.comision().toString();
        lineas.add(linea(texto, hoy, plantilla.comision(), contrapartida, comision, null, null));
        String conciliados = importes.conciliados().toString();
        lineas.add(linea(texto, hoy, plantilla.conciliados(), contrapartida, null, conciliados, null));
        lineas.add(linea(
                plantilla.textoDeErrorAl(fechaDelVale),
                hoy,
                plantilla.sinConciliar(),
                contrapartida,
                null,
                importes.sinConciliar().toString(),
                null));
        lineas.add(linea(texto, hoy, plantilla.sinImporte(), contrapartida, null, null, null));
        return lineas;
    }

    /** Los valores de una línea, en el orden de las columnas de {@link HojaDeAsiento}. */
    private static List<String> linea(
            String texto,
            String fecha,
            Linea fijo,
            String contrapartida,
            String debito,
            String credito,
            String documento) {
        return Arrays.asList(
                texto,
                fecha,
                fijo.tipoDeCuenta(),
                fijo.cuenta(),
                contrapartida,
                null,
                debito,
                credito,
                fijo.departamento(),
                fijo.columnaJ().orElse(null),
                fijo.columnaK().orElse(null),
                fijo.tipoDeTransaccion().orElse(null),
                documento,
                null);
    }

    /** Las dos filas de abajo de la plantilla: las sumas y, bajo el crédito, el débito menos el crédito. */
    private static List<List<String>> totales(Importes importes) {
        return List.of(
                fila(null, importes.debito().toString(), importes.credito().toString()),
                fila(
                        importes.cuadra() ? null : NO_CUADRA,
                        null,
                        importes.diferencia().toString()));
    }

    private static List<String> fila(String texto, String debito, String credito) {
        return Arrays.asList(texto, null, null, null, null, null, debito, credito, null, null, null, null, null, null);
    }

    private static List<List<String>> resumen(
            CorteDeBanco corte, long corridaId, int pagos, SumasFila sumas, Importes importes) {
        List<List<String>> filas = new ArrayList<>();
        filas.add(Arrays.asList("Corte", null, null, corte.fechaDesde() + " a " + corte.fechaHasta()));
        filas.add(Arrays.asList("Corrida", null, null, String.valueOf(corridaId)));
        filas.add(Arrays.asList(
                "Pagos del estado de cuenta",
                String.valueOf(pagos),
                importes.banco().toString(),
                "Los que tienen su cruce confirmado"));
        filas.add(Arrays.asList(
                "Comisión",
                null,
                importes.comision().toString(),
                "La de los vales que pagó el banco: el total de la hoja «Estado de cuenta» del libro de cuadre"));
        filas.add(vales("Vales conciliados", sumas.conciliados(), "Cruzados con las cuentas por cobrar"));
        filas.add(vales(
                "Vales sin conciliar (Err)",
                sumas.sinConciliar(),
                "Los pagó el banco y no cruzaron: están en el archivo de rechazados del banco"));
        filas.add(vales(
                "Fuera del asiento: rechazados por el liquidador",
                sumas.rechazadosPorElLiquidador(),
                "El banco no los pagó. También están en el archivo de rechazados del banco"));
        Money retenciones = Money.exacto(sumas.retencionIva()).mas(Money.exacto(sumas.retencionRenta()));
        filas.add(Arrays.asList(
                "Fuera del asiento: retenciones",
                null,
                retenciones.toString(),
                "IVA " + sumas.retencionIva().toPlainString() + " y renta "
                        + sumas.retencionRenta().toPlainString()
                        + ". El liquidador las descontó del pago y no tienen línea"));
        if (sumas.enEspera().cantidad() > 0) {
            filas.add(vales(
                    "Fuera del asiento: pagados sin comparar",
                    sumas.enEspera(),
                    "Su pago se confirmó después de la última conciliación: vuelva a conciliar el corte"));
        }
        filas.add(Arrays.asList(
                "Control: débito igual a crédito",
                null,
                importes.diferencia().toString(),
                (importes.cuadra() ? "Cuadra. " : NO_CUADRA + ". ") + "Débito " + importes.debito() + "; crédito "
                        + importes.credito()));
        return filas;
    }

    private static List<String> vales(String dato, Vales vales, String detalle) {
        return Arrays.asList(
                dato, String.valueOf(vales.cantidad()), vales.monto().toPlainString(), detalle);
    }
}
