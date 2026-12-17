package com.veris.conciliacion.batch.aplicacion.exportacion;

import static com.veris.conciliacion.batch.excel.LibroDeSalida.TipoDeColumna.ENTERO;
import static com.veris.conciliacion.batch.excel.LibroDeSalida.TipoDeColumna.IMPORTE;
import static com.veris.conciliacion.batch.excel.LibroDeSalida.TipoDeColumna.TEXTO;

import com.veris.conciliacion.batch.aplicacion.auditoria.AuditoriaService;
import com.veris.conciliacion.batch.aplicacion.catalogos.CatalogoQueryService;
import com.veris.conciliacion.batch.aplicacion.corte.CorteQueryService;
import com.veris.conciliacion.batch.aplicacion.corte.CorteQueryService.CorteDeBanco;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService;
import com.veris.conciliacion.batch.aplicacion.estadocuenta.EstadoDeCuentaQueryService.LineaDeLiquidacion;
import com.veris.conciliacion.batch.aplicacion.ingesta.FilasObservadasQueryService;
import com.veris.conciliacion.batch.aplicacion.ingesta.FilasObservadasQueryService.FilaObservada;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService.MovimientoBancario;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaService;
import com.veris.conciliacion.batch.aplicacion.parametros.BankPackQueryService;
import com.veris.conciliacion.batch.excel.LibroDeSalida;
import com.veris.conciliacion.batch.excel.LibroDeSalida.Presentacion;
import com.veris.conciliacion.batch.persistencia.exportacion.ReporteBancoRepository;
import com.veris.conciliacion.core.calculation.CatalogoDeCausales;
import com.veris.conciliacion.core.calculation.CausalExplicada;
import com.veris.conciliacion.core.calculation.CausalExplicada.EnElCatalogo;
import com.veris.conciliacion.core.calculation.CausalExplicada.FueraDelCatalogo;
import com.veris.conciliacion.core.calculation.CausalExplicada.SinCatalogo;
import com.veris.conciliacion.core.calculation.CausalExplicada.SinDescripcion;
import com.veris.conciliacion.core.canonical.Money;
import com.veris.conciliacion.core.puertos.Reloj;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * El reporte de un corte para enviar a su liquidador (OPA-083; AP-276). Solo lleva datos de sus propios archivos: los
 * vales que rechazó, las filas de sus archivos que quedaron observadas o apartadas, sus archivos que no se aceptaron y
 * las liquidaciones cuya acreditación no cuadra o no llegó. Nada de AX ni de caja, ni los errores internos (D-T3). Se
 * genera al momento y no se guarda; su descarga queda en la auditoría (D-T4).
 */
@Service
public class ReporteBancoService {

    /**
     * Provisional: los archivos de una semana llegan el miércoles o el jueves siguientes a su cierre (DIN-01). Un
     * archivo rechazado no tiene corte; se toman los recibidos en los 7 días siguientes al cierre.
     */
    static final int DIAS_DESPUES_DEL_CIERRE = 7;

    private static final String TABLA = "cortes";
    private static final String DESCARGADO = "EXPORTABLE_DESCARGADO";
    private static final String SIN_ACREDITACION = "Sin acreditación";
    private static final DateTimeFormatter FECHA_Y_HORA = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final Map<String, String> TIPOS = Map.of(
            FilasObservadasQueryService.OBSERVADA, "Observada", FilasObservadasQueryService.APARTADA, "Apartada");

    private final ReporteBancoRepository reporte;
    private final CorteQueryService cortes;
    private final CatalogoQueryService catalogos;
    private final EstadoDeCuentaQueryService estadoDeCuenta;
    private final FilasObservadasQueryService filasObservadas;
    private final BankPackQueryService packs;
    private final AuditoriaService auditoria;
    private final Reloj reloj;

    public ReporteBancoService(
            ReporteBancoRepository reporte,
            CorteQueryService cortes,
            CatalogoQueryService catalogos,
            EstadoDeCuentaQueryService estadoDeCuenta,
            FilasObservadasQueryService filasObservadas,
            BankPackQueryService packs,
            AuditoriaService auditoria,
            Reloj reloj) {
        this.reporte = reporte;
        this.cortes = cortes;
        this.catalogos = catalogos;
        this.estadoDeCuenta = estadoDeCuenta;
        this.filasObservadas = filasObservadas;
        this.packs = packs;
        this.auditoria = auditoria;
        this.reloj = reloj;
    }

    /** El reporte, listo para descargar. */
    public record Descarga(String nombre, byte[] contenido) {}

    /**
     * Genera el reporte del corte y registra la descarga en la auditoría.
     *
     * @return vacío si el corte no existe
     */
    @Transactional
    public Optional<Descarga> generar(long corteId, long usuarioId) {
        return cortes.porId(corteId).map(corte -> {
            String banco = catalogos.codigoDeBanco(corte.bancoId()).orElse("liquidador");
            byte[] contenido = libro(List.of(
                    portada(corte, banco),
                    rechazos(corte, banco),
                    observadas(corte),
                    archivosRechazados(corte),
                    acreditaciones(corte)));
            auditoria.registrar(usuarioId, DESCARGADO, TABLA, corteId, Map.of("reporte", "banco"));
            return new Descarga(
                    "reporte-" + banco + "-" + corte.fechaDesde() + "-a-" + corte.fechaHasta() + ".xlsx", contenido);
        });
    }

    private LibroDeSalida.Hoja portada(CorteDeBanco corte, String banco) {
        return new LibroDeSalida.Hoja(
                "Corte",
                List.of("Dato", "Valor"),
                List.of(
                        List.of(
                                "Liquidador",
                                catalogos.nombreDeBanco(corte.bancoId()).orElse(banco)),
                        List.of("Corte", corte.fechaDesde() + " a " + corte.fechaHasta()),
                        List.of("Generado el", enEcuador(reloj.ahora().atOffset(ZoneOffset.UTC)))),
                Collections.nCopies(2, TEXTO),
                Presentacion.FICHA);
    }

    /**
     * Los vales rechazados, con su causal y lo que dice de ella el catálogo vigente del liquidador (CA-035-02; AP-280).
     */
    private LibroDeSalida.Hoja rechazos(CorteDeBanco corte, String banco) {
        Optional<CatalogoDeCausales> catalogo =
                packs.packDe(banco).flatMap(pack -> pack.pack().catalogoDeCausales());
        List<List<String>> filas = reporte.rechazos(corte.id()).stream()
                .map(rechazo -> Arrays.asList(
                        rechazo.liquidacion(),
                        rechazo.lote(),
                        rechazo.voucher(),
                        rechazo.autorizacion(),
                        texto(rechazo.fecha()),
                        Money.exacto(rechazo.valor()).toString(),
                        rechazo.causal(),
                        descripcionDeLaCausal(rechazo.causal(), catalogo),
                        rechazo.archivo(),
                        texto(rechazo.fila())))
                .toList();
        return new LibroDeSalida.Hoja(
                "Vales rechazados",
                List.of(
                        "Liquidación",
                        "Lote",
                        "Vale",
                        "Autorización",
                        "Fecha del vale",
                        "Valor",
                        "Causal",
                        "Descripción de la causal",
                        "Archivo",
                        "Fila"),
                filas,
                List.of(TEXTO, TEXTO, TEXTO, TEXTO, TEXTO, IMPORTE, TEXTO, TEXTO, TEXTO, ENTERO),
                Presentacion.LISTA_CON_TOTAL);
    }

    /** La descripción del catálogo, o por qué no la hay (D1 y D3 de AP-280). También la usa el libro de cuadre. */
    public static String descripcionDeLaCausal(String causal, Optional<CatalogoDeCausales> catalogo) {
        return CausalExplicada.de(causal, catalogo)
                .map(explicada -> switch (explicada) {
                    case EnElCatalogo enElCatalogo -> enElCatalogo.descripcion();
                    case SinDescripcion sinDescripcion -> "Sin descripción en el catálogo";
                    case FueraDelCatalogo fuera -> "Fuera del catálogo";
                    case SinCatalogo sinCatalogo -> "Sin catálogo de causales";
                })
                .orElse("");
    }

    private LibroDeSalida.Hoja observadas(CorteDeBanco corte) {
        List<List<String>> filas = new ArrayList<>();
        for (long archivo : reporte.liquidacionesDelCorte(corte.id())) {
            filasObservadas.deArchivo(archivo).ifPresent(delArchivo -> {
                for (FilaObservada fila : delArchivo.filas()) {
                    filas.add(Arrays.asList(
                            delArchivo.nombre(),
                            String.valueOf(fila.fila()),
                            TIPOS.getOrDefault(fila.tipo(), fila.tipo()),
                            fila.motivo(),
                            fila.contenido().stream()
                                    .map(celda -> celda.columna() + ": " + (celda.valor() == null ? "" : celda.valor()))
                                    .collect(Collectors.joining("; "))));
                }
            });
        }
        return new LibroDeSalida.Hoja(
                "Filas con observaciones",
                List.of("Archivo", "Fila", "Tipo", "Qué tiene la fila", "Contenido de la fila"),
                filas,
                List.of(TEXTO, ENTERO, TEXTO, TEXTO, TEXTO),
                Presentacion.LISTA);
    }

    private LibroDeSalida.Hoja archivosRechazados(CorteDeBanco corte) {
        List<List<String>> filas = reporte
                .rechazadosEntre(
                        corte.bancoId(),
                        corte.fechaHasta(),
                        corte.fechaHasta().plusDays(DIAS_DESPUES_DEL_CIERRE),
                        IngestaService.MOTIVO_DESHABILITADO)
                .stream()
                .map(archivo -> Arrays.asList(archivo.nombre(), enEcuador(archivo.recibidoAt()), archivo.motivo()))
                .toList();
        return new LibroDeSalida.Hoja(
                "Archivos rechazados",
                List.of("Archivo", "Recibido el", "Por qué no se aceptó"),
                filas,
                Collections.nCopies(3, TEXTO),
                Presentacion.LISTA);
    }

    private LibroDeSalida.Hoja acreditaciones(CorteDeBanco corte) {
        List<List<String>> filas = estadoDeCuenta
                .vista(corte.id())
                .map(vista -> vista.liquidaciones().stream()
                        .flatMap(linea -> situacion(linea).map(situacion -> acreditacion(linea, situacion)).stream())
                        .toList())
                .orElse(List.of());
        return new LibroDeSalida.Hoja(
                "Acreditaciones",
                List.of(
                        "Liquidación",
                        "Valor esperado",
                        "Valor acreditado",
                        "Diferencia",
                        "Fecha del crédito",
                        "Situación"),
                filas,
                List.of(TEXTO, IMPORTE, IMPORTE, IMPORTE, TEXTO, TEXTO),
                Presentacion.LISTA_CON_TOTAL);
    }

    /**
     * Lo que se reclama al liquidador (AP-277): la acreditación con otro monto, la decida o no una persona, y la
     * liquidación sin pago, también cuando se rechazó el único crédito posible. Lo demás no va.
     */
    static Optional<String> situacion(LineaDeLiquidacion linea) {
        return switch (linea.resultado()) {
            case SIN_ACREDITACION, RECHAZADA -> Optional.of(SIN_ACREDITACION);
            case CONFIRMADA_CON_DIFERENCIA -> Optional.of("Aceptada con diferencia");
            case CON_DIFERENCIA, PROPUESTA -> linea.conDiferencia() ? Optional.of("Con diferencia") : Optional.empty();
            case CONFIRMADA, POR_CRUZAR, COLISION, PENDIENTE_LEGITIMO -> Optional.empty();
        };
    }

    /**
     * Sin acreditación no lleva el crédito: si hubo uno, se rechazó o se descartó porque no era el suyo. El pago en
     * varios créditos (AP-296) lleva su suma y la fecha del último.
     */
    static List<String> acreditacion(LineaDeLiquidacion linea, String situacion) {
        List<MovimientoBancario> pago = SIN_ACREDITACION.equals(situacion) ? List.of() : linea.pagadaCon();
        return Arrays.asList(
                linea.numeroLiquidacion().orElse(null),
                linea.valorEsperado().toString(),
                pago.isEmpty() ? null : linea.acreditado().toString(),
                pago.isEmpty() ? null : linea.diferencia().map(Money::toString).orElse(null),
                pago.stream()
                        .map(MovimientoBancario::fecha)
                        .max(Comparator.naturalOrder())
                        .map(Object::toString)
                        .orElse(null),
                situacion);
    }

    private static byte[] libro(List<LibroDeSalida.Hoja> hojas) {
        try (ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            LibroDeSalida.escribir(hojas, salida);
            return salida.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String enEcuador(OffsetDateTime momento) {
        return momento.atZoneSameInstant(Reloj.ZONA_NEGOCIO).format(FECHA_Y_HORA);
    }

    private static String texto(Object valor) {
        return valor == null ? null : valor.toString();
    }
}
