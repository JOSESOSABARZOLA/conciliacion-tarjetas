package com.veris.conciliacion.batch.aplicacion.exportacion;

import com.veris.conciliacion.batch.aplicacion.auditoria.AuditoriaService;
import com.veris.conciliacion.batch.aplicacion.calculo.CalculoQueryService;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService.UltimaCorrida;
import com.veris.conciliacion.batch.aplicacion.corte.CorteQueryService;
import com.veris.conciliacion.batch.aplicacion.corte.CorteQueryService.CorteDeBanco;
import com.veris.conciliacion.batch.aplicacion.cruce.CruceQueryService;
import com.veris.conciliacion.batch.aplicacion.errores.ErrorConciliacionQueryService;
import com.veris.conciliacion.batch.aplicacion.errores.ErrorConciliacionQueryService.ErrorDeLaBandeja;
import com.veris.conciliacion.batch.aplicacion.errores.RastroDeErrorQueryService;
import com.veris.conciliacion.batch.aplicacion.errores.RastroDeErrorQueryService.Complemento;
import com.veris.conciliacion.batch.aplicacion.errores.RastroDeErrorQueryService.Hecho;
import com.veris.conciliacion.batch.aplicacion.exportacion.ExportacionNoValida.Motivo;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService.PartidaParaExportar;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService.FiltrosDeTransacciones;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService.TransaccionDelCorte;
import com.veris.conciliacion.batch.excel.LibroDeSalida;
import com.veris.conciliacion.batch.persistencia.exportacion.ExportableRepository;
import com.veris.conciliacion.batch.persistencia.exportacion.ExportableRepository.ExportableFila;
import com.veris.conciliacion.batch.persistencia.exportacion.ExportableRepository.ExportableGuardado;
import com.veris.conciliacion.batch.persistencia.exportacion.ExportableRepository.ExportableNuevo;
import com.veris.conciliacion.core.canonical.Money;
import com.veris.conciliacion.core.puertos.AlmacenArchivos;
import com.veris.conciliacion.core.puertos.AlmacenArchivos.ArchivoAlmacenado;
import com.veris.conciliacion.core.puertos.Reloj;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Los exportables del periodo (CMP-XLS; SCR-015; HU-052): el Excel de lo conciliado y el de los errores de un corte.
 * Cada uno se guarda en el almacén con su huella y queda registrado y auditado. Las columnas son provisionales hasta que
 * VERIS las defina (G-33; AP-228).
 */
@Service
public class ExportableService {

    public static final String CONCILIADO = "CONCILIADO_PERIODO";
    public static final String ERRORES = "ERRORES_NO_CRUZADOS";

    private static final String TABLA = "exportables_excel";
    private static final String NINGUNO = "";
    private static final Set<String> CONCILIADOS = Set.of("CONCILIADA", "EXPORTADA", "CONTABILIZADA");
    private static final List<String> COLUMNAS_CONCILIADO = List.of(
            "Liquidación",
            "Vale",
            "Lote",
            "Autorización",
            "Marca",
            "Valor",
            "Comisión",
            "Estado",
            "Asiento de la cuenta por cobrar",
            "Documento del ERP",
            "Fecha del vale",
            "Fecha en AX",
            "Días de diferencia (AX − vale)");
    /** Las del error de la bandeja, más su rastro (AP-276): de dónde vino, sus candidatas y lo último que se hizo. */
    private static final List<String> COLUMNAS_ERRORES = List.of(
            "Vale",
            "Lote",
            "Autorización",
            "Fecha del vale",
            "Liquidación",
            "Archivo",
            "Fila",
            "Valor del liquidador",
            "Valor en el ERP",
            "Diferencia (liquidador − ERP)",
            "Cuentas por cobrar candidatas",
            "Motivo",
            "Qué pasó",
            "Qué hacer",
            "Estado",
            "Asignado a",
            "Corrida",
            "Abierto el",
            "Reprocesos",
            "Última acción");

    /** Fecha y hora en la zona del negocio, para las columnas del Excel de errores. */
    private static final DateTimeFormatter FECHA_Y_HORA = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    /** Un exportable listo para descargar. */
    public record Descarga(String nombre, byte[] contenido) {}

    /** Un exportable del historial (esquema {@code Exportable}). */
    public record ExportableListado(
            long id,
            String tipo,
            Optional<Long> bancoId,
            Optional<String> periodo,
            Optional<Long> corridaId,
            int totalFilas,
            String hash,
            OffsetDateTime generadoAt,
            String generadoPor) {}

    public record PaginaDeExportables(
            List<ExportableListado> contenido, int pagina, int tamano, long totalElementos, int totalPaginas) {}

    private final ExportableRepository exportables;
    private final CorteQueryService cortes;
    private final CorridaQueryService corridas;
    private final VoucherQueryService vouchers;
    private final CalculoQueryService calculos;
    private final ExportacionQueryService exportaciones;
    private final CruceQueryService cruces;
    private final IngestaQueryService ingesta;
    private final ErrorConciliacionQueryService errores;
    private final RastroDeErrorQueryService rastros;
    private final UsuarioQueryService usuarios;
    private final AlmacenArchivos almacen;
    private final AuditoriaService auditoria;

    public ExportableService(
            ExportableRepository exportables,
            CorteQueryService cortes,
            CorridaQueryService corridas,
            VoucherQueryService vouchers,
            CalculoQueryService calculos,
            ExportacionQueryService exportaciones,
            CruceQueryService cruces,
            IngestaQueryService ingesta,
            ErrorConciliacionQueryService errores,
            RastroDeErrorQueryService rastros,
            UsuarioQueryService usuarios,
            AlmacenArchivos almacen,
            AuditoriaService auditoria) {
        this.exportables = exportables;
        this.cortes = cortes;
        this.corridas = corridas;
        this.vouchers = vouchers;
        this.calculos = calculos;
        this.exportaciones = exportaciones;
        this.cruces = cruces;
        this.ingesta = ingesta;
        this.errores = errores;
        this.rastros = rastros;
        this.usuarios = usuarios;
        this.almacen = almacen;
        this.auditoria = auditoria;
    }

    /** El Excel de lo conciliado del corte: sus vales conciliados, exportados o contabilizados (OPA-047). */
    @Transactional
    public Descarga conciliado(long corteId, long usuarioId) {
        CorteDeBanco corte = corte(corteId);
        List<TransaccionDelCorte> vales = vouchers.todasDelCorte(
                corteId, new FiltrosDeTransacciones(CONCILIADOS, Optional.empty(), Optional.empty()));
        List<Long> ids = vales.stream().map(TransaccionDelCorte::id).toList();
        Map<Long, Money> comisiones = calculos.comisiones(ids);
        Map<Long, String> documentos = exportaciones.documentosDelErp(ids);
        Map<Long, List<Long>> partidasDelVale = cruces.partidaDeCadaVoucher(ids);
        Map<Long, PartidaParaExportar> partidas = ingesta.partidasParaExportar(
                partidasDelVale.values().stream().flatMap(List::stream).toList());
        List<List<String>> filas = new ArrayList<>();
        for (TransaccionDelCorte vale : vales) {
            // Una partida en varias líneas lleva todos sus asientos (AP-364), y sus fechas en el mismo orden (AP-402)
            List<PartidaParaExportar> suyas = partidasDelVale.getOrDefault(vale.id(), List.of()).stream()
                    .map(partidas::get)
                    .filter(Objects::nonNull)
                    .toList();
            String asientos = enUnaCelda(suyas, PartidaParaExportar::asiento);
            filas.add(Arrays.asList(
                    vale.liquidacion(),
                    vale.voucher(),
                    vale.lote(),
                    vale.autorizacion(),
                    vale.marca(),
                    vale.valorBruto().toString(),
                    Optional.ofNullable(comisiones.get(vale.id()))
                            .map(Money::toString)
                            .orElse(null),
                    vale.estado(),
                    asientos.isEmpty() ? null : asientos,
                    documentos.get(vale.id()),
                    vale.fecha().toString(),
                    enUnaCelda(suyas, partida -> Objects.toString(partida.fecha(), "—")),
                    enUnaCelda(suyas, partida -> diasDeDiferencia(vale, partida))));
        }
        return registrar(corte, CONCILIADO, "conciliado", "Conciliado", COLUMNAS_CONCILIADO, filas, usuarioId);
    }

    private static String enUnaCelda(List<PartidaParaExportar> partidas, Function<PartidaParaExportar, String> dato) {
        return partidas.stream().map(dato).collect(Collectors.joining("; "));
    }

    /** Los días de la fecha del vale a la de su cuenta por cobrar: negativo si AX tiene una anterior (AP-402). */
    private static String diasDeDiferencia(TransaccionDelCorte vale, PartidaParaExportar partida) {
        return partida.fecha() == null ? "—" : Long.toString(ChronoUnit.DAYS.between(vale.fecha(), partida.fecha()));
    }

    /** El Excel de los errores del corte, abiertos y tratados, con su motivo y su diagnóstico (OPA-048). */
    @Transactional
    public Descarga errores(long corteId, long usuarioId) {
        CorteDeBanco corte = corte(corteId);
        List<List<String>> filas = new ArrayList<>();
        Map<Long, Complemento> complementos = rastros.complementosDelCorte(corteId);
        for (ErrorDeLaBandeja error : errores.todosDelCorte(corteId)) {
            Optional<Complemento> complemento = Optional.ofNullable(complementos.get(error.id()));
            filas.add(Arrays.asList(
                    error.voucher(),
                    error.lote(),
                    error.autorizacion(),
                    complemento.map(c -> c.fecha().toString()).orElse(null),
                    complemento.map(Complemento::liquidacion).orElse(null),
                    complemento.map(Complemento::archivo).orElse(null),
                    complemento.flatMap(Complemento::fila).map(String::valueOf).orElse(null),
                    texto(error.valorBanco()),
                    texto(error.valorErp()),
                    texto(error.diferencia()),
                    complemento.flatMap(Complemento::candidatas).orElse(null),
                    error.etiqueta(),
                    error.detalle(),
                    error.queHacer(),
                    error.estado(),
                    error.asignadoA()
                            .map(ErrorConciliacionQueryService.Asignado::nombre)
                            .orElse(null),
                    complemento
                            .flatMap(Complemento::corridaId)
                            .map(String::valueOf)
                            .orElse(null),
                    complemento.map(c -> enEcuador(c.abiertoAt())).orElse(null),
                    complemento.map(c -> String.valueOf(c.intentosReproceso())).orElse(null),
                    complemento
                            .flatMap(Complemento::ultimaAccion)
                            .map(ExportableService::ultimaAccion)
                            .orElse(null)));
        }
        return registrar(corte, ERRORES, "errores", "Errores", COLUMNAS_ERRORES, filas, usuarioId);
    }

    /** El historial de exportables, del más reciente al más antiguo (OPA-049). */
    @Transactional(readOnly = true)
    public PaginaDeExportables historial(
            Optional<Long> bancoId, Optional<String> periodo, Optional<String> tipo, int pagina, int tamano) {
        long total = exportables.contar(bancoId.orElse(null), periodo.orElse(null), tipo.orElse(null));
        List<ExportableFila> filas = exportables.pagina(
                bancoId.orElse(null), periodo.orElse(null), tipo.orElse(null), (long) pagina * tamano, tamano);
        Map<Long, String> nombres = usuarios.nombres(
                filas.stream().map(ExportableFila::generadoPor).distinct().toList());
        List<ExportableListado> contenido = filas.stream()
                .map(fila -> new ExportableListado(
                        fila.id(),
                        fila.tipo(),
                        Optional.ofNullable(fila.bancoId()),
                        Optional.ofNullable(fila.periodo()),
                        Optional.ofNullable(fila.corridaId()),
                        fila.totalFilas(),
                        fila.hash(),
                        fila.generadoAt(),
                        nombres.getOrDefault(fila.generadoPor(), "Usuario " + fila.generadoPor())))
                .toList();
        return new PaginaDeExportables(contenido, pagina, tamano, total, (int) ((total + tamano - 1) / tamano));
    }

    /**
     * Los bytes exactos de un exportable archivado, tras comprobar su huella; no lo vuelve a generar (OPA-079; AP-231).
     * La descarga queda auditada.
     */
    @Transactional
    public Descarga archivado(long exportableId, long usuarioId) {
        ExportableGuardado guardado = exportables
                .guardado(exportableId)
                .orElseThrow(() -> new ExportacionNoValida(
                        Motivo.EXPORTACION_INEXISTENTE, "No existe el exportable " + exportableId));
        byte[] contenido;
        try (InputStream entrada = almacen.abrir(guardado.ruta())) {
            contenido = entrada.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        if (!sha256(contenido).equals(guardado.hash())) {
            throw new IllegalStateException("El exportable " + exportableId + " no coincide con su huella");
        }
        auditoria.registrar(usuarioId, "EXPORTABLE_DESCARGADO", TABLA, exportableId, Map.of("hash", guardado.hash()));
        String sufijo = CONCILIADO.equals(guardado.tipo()) ? "conciliado" : "errores";
        return new Descarga("exportable-" + exportableId + "-" + sufijo + ".xlsx", contenido);
    }

    /** El periodo de un exportable: el rango del corte (PMD-03). */
    public static String periodo(CorteDeBanco corte) {
        return corte.fechaDesde() + " a " + corte.fechaHasta();
    }

    private Descarga registrar(
            CorteDeBanco corte,
            String tipo,
            String sufijo,
            String hoja,
            List<String> columnas,
            List<List<String>> filas,
            long usuarioId) {
        byte[] contenido = libro(new LibroDeSalida.Hoja(hoja, columnas, filas));
        ArchivoAlmacenado guardado = almacen.guardar(new ByteArrayInputStream(contenido), contenido.length);
        Long corrida =
                corridas.ultimaCompletada(corte.id()).map(UltimaCorrida::id).orElse(null);
        long id = exportables.insertar(new ExportableNuevo(
                corrida,
                corte.bancoId(),
                periodo(corte),
                tipo,
                guardado.ruta(),
                guardado.huella(),
                filas.size(),
                usuarioId));
        Map<String, String> contexto = Map.of(
                "corte_id", Long.toString(corte.id()),
                "filas", Integer.toString(filas.size()),
                "hash", guardado.huella(),
                "corrida_id", Objects.toString(corrida, NINGUNO));
        auditoria.registrar(usuarioId, "EXPORTABLE_EXCEL_GENERADO", TABLA, id, contexto);
        auditoria.registrar(usuarioId, "EXPORTABLE_DESCARGADO", TABLA, id, contexto);
        return new Descarga("corte-" + corte.id() + "-" + sufijo + ".xlsx", contenido);
    }

    private CorteDeBanco corte(long corteId) {
        return cortes.porId(corteId)
                .orElseThrow(() -> new ExportacionNoValida(Motivo.CORTE_INEXISTENTE, "No existe el corte " + corteId));
    }

    private static byte[] libro(LibroDeSalida.Hoja hoja) {
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        try {
            LibroDeSalida.escribir(List.of(hoja), salida);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return salida.toByteArray();
    }

    private static String sha256(byte[] contenido) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(contenido));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("La JVM no tiene SHA-256", e);
        }
    }

    private static String texto(Money importe) {
        return importe == null ? null : importe.toString();
    }

    private static String enEcuador(OffsetDateTime momento) {
        return momento.atZoneSameInstant(Reloj.ZONA_NEGOCIO).format(FECHA_Y_HORA);
    }

    /** «Error descartado — Analista, 2026-12-06 10:15»; sin quién, lo hizo el motor. */
    private static String ultimaAccion(Hecho hecho) {
        return hecho.accion() + " — " + hecho.quien().orElse("el motor") + ", " + enEcuador(hecho.fecha());
    }
}
