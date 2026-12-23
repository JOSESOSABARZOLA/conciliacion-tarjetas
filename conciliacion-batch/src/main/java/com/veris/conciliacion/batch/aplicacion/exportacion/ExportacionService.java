package com.veris.conciliacion.batch.aplicacion.exportacion;

import com.veris.conciliacion.batch.aplicacion.auditoria.AuditoriaService;
import com.veris.conciliacion.batch.aplicacion.catalogos.CatalogoQueryService;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService.DetalleDeCorrida;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService.EtapasDelCorte;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService.ResultadosDeCorrida;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService.UltimaCorrida;
import com.veris.conciliacion.batch.aplicacion.corte.CorteQueryService;
import com.veris.conciliacion.batch.aplicacion.corte.CorteQueryService.CorteDeBanco;
import com.veris.conciliacion.batch.aplicacion.cruce.CruceQueryService;
import com.veris.conciliacion.batch.aplicacion.errores.ErrorConciliacionQueryService;
import com.veris.conciliacion.batch.aplicacion.exportacion.ExportacionNoValida.Motivo;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService.PartidaParaExportar;
import com.veris.conciliacion.batch.aplicacion.parametros.BankPackQueryService;
import com.veris.conciliacion.batch.aplicacion.parametros.PackDesplegado;
import com.veris.conciliacion.batch.aplicacion.voucher.EstadoVoucherService;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService;
import com.veris.conciliacion.batch.aplicacion.voucher.VoucherQueryService.VoucherDeCorrida;
import com.veris.conciliacion.batch.persistencia.exportacion.ExportacionRepository;
import com.veris.conciliacion.batch.persistencia.exportacion.ExportacionRepository.ExportacionFila;
import com.veris.conciliacion.batch.persistencia.exportacion.ExportacionRepository.ExportacionNueva;
import com.veris.conciliacion.batch.persistencia.exportacion.ExportacionRepository.LineaNueva;
import com.veris.conciliacion.core.canonical.Money;
import com.veris.conciliacion.core.control.Recuento;
import com.veris.conciliacion.core.exporterp.ArchivoContable;
import com.veris.conciliacion.core.exporterp.ArchivoNoValido;
import com.veris.conciliacion.core.exporterp.FormatoCsv;
import com.veris.conciliacion.core.exporterp.PlantillaContable;
import com.veris.conciliacion.core.expresiones.Valor;
import com.veris.conciliacion.core.puertos.AlmacenArchivos;
import com.veris.conciliacion.core.puertos.AlmacenArchivos.ArchivoAlmacenado;
import com.veris.conciliacion.core.puertos.Reloj;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * El dueño de {@code exportaciones_erp} y {@code exportacion_detalle} (CMP-EXP; FLN-10): genera el archivo al ERP de un
 * corte y lo entrega por descarga, el canal interino (PDA-11). Para el 04-dic, solo la plantilla de cuentas por cobrar
 * (AP-192).
 */
@Service
public class ExportacionService {

    /** La plantilla de cuentas por cobrar, en el contrato y en el modelo. */
    public static final String PLANTILLA_CXC = "CXC";

    private static final Logger LOG = LoggerFactory.getLogger(ExportacionService.class);

    private static final String TIPO_CXC = "cxc";
    private static final String TABLA = "exportaciones_erp";
    private static final String CORTE_ABIERTO = "ABIERTO";
    private static final String CONCILIADA = "CONCILIADA";
    /** El campo cuyo total se controla al releer (VF-37): el valor de cada vale. */
    private static final String CAMPO_DE_VALOR = "valor_total";
    /** Cuántos ids van en cada consulta: el controlador de PostgreSQL admite 32.767 parámetros por sentencia. */
    private static final int IDS_POR_CONSULTA = 1_000;

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final ExportacionRepository exportaciones;
    private final CorteQueryService cortes;
    private final CatalogoQueryService catalogos;
    private final BankPackQueryService packs;
    private final CorridaQueryService corridas;
    private final ErrorConciliacionQueryService errores;
    private final VoucherQueryService vouchers;
    private final CruceQueryService cruces;
    private final IngestaQueryService ingesta;
    private final EstadoVoucherService estados;
    private final AlmacenArchivos almacen;
    private final AuditoriaService auditoria;
    private final Reloj reloj;

    public ExportacionService(
            ExportacionRepository exportaciones,
            CorteQueryService cortes,
            CatalogoQueryService catalogos,
            BankPackQueryService packs,
            CorridaQueryService corridas,
            ErrorConciliacionQueryService errores,
            VoucherQueryService vouchers,
            CruceQueryService cruces,
            IngestaQueryService ingesta,
            EstadoVoucherService estados,
            AlmacenArchivos almacen,
            AuditoriaService auditoria,
            Reloj reloj) {
        this.exportaciones = exportaciones;
        this.cortes = cortes;
        this.catalogos = catalogos;
        this.packs = packs;
        this.corridas = corridas;
        this.errores = errores;
        this.vouchers = vouchers;
        this.cruces = cruces;
        this.ingesta = ingesta;
        this.estados = estados;
        this.almacen = almacen;
        this.auditoria = auditoria;
        this.reloj = reloj;
    }

    /**
     * Lo que se pide (los campos de {@code POST /exportaciones}).
     *
     * @param fechaContable la única fecha contable de todas las líneas (CA-043-03)
     * @param plantillas las que se generan; hoy, solo {@value #PLANTILLA_CXC}
     * @param confirmarParcial si se exporta aunque queden errores abiertos en el corte
     */
    public record Solicitud(long corteId, LocalDate fechaContable, List<String> plantillas, boolean confirmarParcial) {}

    /** Un archivo generado, con lo que se muestra antes de entregarlo (SEC-124). */
    public record ArchivoGenerado(
            long id, String plantilla, String nombre, int totalLineas, Money totalValor, String hash, String estado) {}

    /** Lo generado en una petición. */
    public record Generada(UUID grupoExport, List<ArchivoGenerado> archivos) {}

    /** El archivo tal como se guardó, para descargarlo. */
    public record Descarga(String nombre, byte[] contenido, String hash) {}

    /**
     * TRX-10: genera el archivo de cuentas por cobrar del corte con los vouchers conciliados que todavía no se
     * exportaron (RB-32), lo relee (VF-37), lo guarda con su huella y registra la exportación y sus líneas. Los vouchers
     * pasan a {@code EXPORTADA}.
     *
     * @throws ExportacionNoValida si la corrida del corte no cuadra (CA-024-02), si quedan errores abiertos sin
     *     confirmar la exportación parcial, si no hay nada que exportar (CA-043-04) o si el archivo no se puede escribir
     */
    @Transactional
    public Generada generar(Solicitud solicitud, long usuarioId) {
        CorteDeBanco corte = cortes.porId(solicitud.corteId())
                .orElseThrow(() ->
                        new ExportacionNoValida(Motivo.CORTE_INEXISTENTE, "No existe el corte " + solicitud.corteId()));
        String banco = catalogos.codigoDeBanco(corte.bancoId()).orElseThrow();
        PackDesplegado pack = packs.packDe(banco)
                .orElseThrow(() ->
                        new ExportacionNoValida(Motivo.SIN_PACK, "El banco " + banco + " no tiene un pack habilitado"));
        comprobarQueSePuedeExportar(solicitud, corte);
        PlantillaContable plantilla = plantillaCxc(pack);
        FormatoCsv formato = pack.pack()
                .formatoCsv()
                .orElseThrow(() -> new ExportacionNoValida(
                        Motivo.SIN_PACK, "El pack de " + banco + " no da el formato del archivo"));

        List<VoucherDeCorrida> conciliados = vouchers.conciliadosDelCorte(corte.id());
        if (conciliados.isEmpty()) {
            throw new ExportacionNoValida(
                    Motivo.NADA_POR_EXPORTAR,
                    "El corte no tiene vales conciliados por exportar: los que había ya se"
                            + " exportaron (CA-043-04)");
        }
        List<LineasDelVale> lineas = lineas(conciliados, solicitud.fechaContable());
        ArchivoContable.Serializado archivo;
        try {
            archivo = ArchivoContable.serializar(plantilla, formato, todas(lineas), CAMPO_DE_VALOR);
        } catch (ArchivoNoValido e) {
            throw new ExportacionNoValida(Motivo.ARCHIVO_NO_VALIDO, e.getMessage());
        }
        ArchivoAlmacenado guardado = guardarYReleer(archivo, plantilla, formato);

        UUID grupo = UUID.randomUUID();
        long id = exportaciones.crear(new ExportacionNueva(
                grupo,
                corte.bancoId(),
                corte.id(),
                PLANTILLA_CXC,
                solicitud.fechaContable(),
                guardado.ruta(),
                guardado.huella(),
                archivo.totalLineas(),
                archivo.totalValor().valor(),
                pack.bankPackId(),
                usuarioId));
        // Una fila por vale, con el número de su primera línea; el de varias líneas guarda todas, en un arreglo
        // (AP-364)
        List<LineaNueva> detalle = new ArrayList<>();
        int siguiente = 0;
        for (LineasDelVale delVale : lineas) {
            int cuantas = delVale.lineas().size();
            List<Map<String, String>> suyas = archivo.lineas().subList(siguiente, siguiente + cuantas);
            detalle.add(new LineaNueva(
                    delVale.valeId(), siguiente + 1, JSON.writeValueAsString(cuantas == 1 ? suyas.getFirst() : suyas)));
            siguiente += cuantas;
        }
        try {
            exportaciones.insertarDetalle(id, detalle);
        } catch (DuplicateKeyException e) {
            throw new ExportacionNoValida(
                    Motivo.NADA_POR_EXPORTAR, "Otro archivo ya incluye alguno de estos vales (VF-36)");
        }
        enTrozos(conciliados.stream().map(VoucherDeCorrida::id).toList(), estados::exportar);
        auditoria.registrar(
                usuarioId,
                "EXPORT_GENERADA",
                TABLA,
                id,
                Map.of(
                        "corte_id", Long.toString(corte.id()),
                        "plantilla", PLANTILLA_CXC,
                        "lineas", Integer.toString(archivo.totalLineas()),
                        "total", archivo.totalValor().toString(),
                        "hash", guardado.huella()));
        LOG.info(
                "Exportación {} generada (RLG-07): plantilla {}, corte {}, {} líneas, huella {}",
                id,
                PLANTILLA_CXC,
                corte.id(),
                archivo.totalLineas(),
                guardado.huella());
        return new Generada(
                grupo,
                List.of(new ArchivoGenerado(
                        id,
                        PLANTILLA_CXC,
                        nombre(banco, corte, solicitud.fechaContable()),
                        archivo.totalLineas(),
                        archivo.totalValor(),
                        guardado.huella(),
                        "GENERADA")));
    }

    /** Una plantilla que se puede generar: cuántas líneas y por cuánto (OPA-038). */
    public record PlantillaDisponible(String plantilla, int lineas, Money total) {}

    /** Lo que se puede exportar del corte y lo que queda pendiente (OPA-038). */
    public record Opciones(List<PlantillaDisponible> plantillas, long erroresPendientes, long debilesPendientes) {}

    @Transactional(readOnly = true)
    public Opciones opciones(long corteId) {
        CorteDeBanco corte = cortes.porId(corteId)
                .orElseThrow(() -> new ExportacionNoValida(Motivo.CORTE_INEXISTENTE, "No existe el corte " + corteId));
        List<VoucherDeCorrida> conciliados = vouchers.conciliadosDelCorte(corte.id());
        Money total = conciliados.stream().map(VoucherDeCorrida::valor).reduce(Money.CERO, Money::mas);
        long debiles = vouchers.propuestasDebilesDelCorte(corte.id());
        return new Opciones(
                List.of(new PlantillaDisponible(PLANTILLA_CXC, conciliados.size(), total)),
                errores.abiertosDelCorte(corte.id()),
                debiles);
    }

    /** Una regla de la validación previa, para mostrarla (OPA-039). */
    public record Validacion(String regla, boolean ok, String detalle) {}

    /**
     * El control contable de la vista previa (DIN-23; AP-228): el total que declara el archivo del liquidador, el de la
     * plantilla y el resto (los vales que no se exportan ahora, por su estado); cuadra si el total es la plantilla más el
     * resto y las diferencias aceptadas con el importe de la cuenta por cobrar (AP-367). Los registros excluidos no
     * cuentan, igual que en la ecuación de control de la corrida.
     */
    public record Control(Money banco, Money cxc, Money resto, Money diferencias, boolean cuadra) {}

    /** Una línea de la vista previa, tal como irá al archivo, por nombre de columna. */
    public record LineaPrevia(int nroLinea, Map<String, String> campos) {}

    /** La vista previa: nada se guarda (OPA-039; FLN-10 p. 1). */
    public record VistaPrevia(
            List<Validacion> validaciones, Control control, String plantilla, List<LineaPrevia> lineas) {}

    /** Cuántas líneas muestra la vista previa (FLN-10 p. 1). */
    private static final int LINEAS_DE_VISTA_PREVIA = 50;

    @Transactional(readOnly = true)
    public VistaPrevia previsualizar(Solicitud solicitud) {
        CorteDeBanco corte = cortes.porId(solicitud.corteId())
                .orElseThrow(() ->
                        new ExportacionNoValida(Motivo.CORTE_INEXISTENTE, "No existe el corte " + solicitud.corteId()));
        String banco = catalogos.codigoDeBanco(corte.bancoId()).orElseThrow();
        PackDesplegado pack = packs.packDe(banco)
                .orElseThrow(() ->
                        new ExportacionNoValida(Motivo.SIN_PACK, "El banco " + banco + " no tiene un pack habilitado"));
        List<Validacion> validaciones = new ArrayList<>(comprobaciones(solicitud, corte).stream()
                .map(comprobacion -> new Validacion(comprobacion.regla(), comprobacion.ok(), comprobacion.detalle()))
                .toList());
        List<VoucherDeCorrida> conciliados = vouchers.conciliadosDelCorte(corte.id());
        validaciones.add(new Validacion(
                "HAY_QUE_EXPORTAR",
                !conciliados.isEmpty(),
                "El corte no tiene vales conciliados por exportar: los que había ya se exportaron (CA-043-04)"));
        Money deLosVales = conciliados.stream().map(VoucherDeCorrida::valor).reduce(Money.CERO, Money::mas);
        Money cxc = deLosVales;
        List<LineaPrevia> previas = new ArrayList<>();
        if (!conciliados.isEmpty()) {
            try {
                PlantillaContable plantilla = plantillaCxc(pack);
                FormatoCsv formato = pack.pack().formatoCsv().orElseThrow();
                ArchivoContable.Serializado archivo = ArchivoContable.serializar(
                        plantilla, formato, todas(lineas(conciliados, solicitud.fechaContable())), CAMPO_DE_VALOR);
                cxc = archivo.totalValor();
                for (int i = 0;
                        i < Math.min(LINEAS_DE_VISTA_PREVIA, archivo.lineas().size());
                        i++) {
                    previas.add(new LineaPrevia(i + 1, archivo.lineas().get(i)));
                }
                validaciones.add(new Validacion("ARCHIVO_VALIDO", true, "El archivo se escribe según el pack (VF-37)"));
            } catch (ArchivoNoValido e) {
                validaciones.add(new Validacion("ARCHIVO_VALIDO", false, e.getMessage()));
            }
        }
        return new VistaPrevia(validaciones, control(corte, cxc, deLosVales.menos(cxc)), PLANTILLA_CXC, previas);
    }

    /**
     * @param diferencias lo que va de los vales a lo que lleva el archivo: las diferencias aceptadas con el importe de
     *     la cuenta por cobrar (AP-367)
     */
    private Control control(CorteDeBanco corte, Money cxc, Money diferencias) {
        Optional<DetalleDeCorrida> corrida =
                corridas.ultimaCompletada(corte.id()).map(UltimaCorrida::id).flatMap(corridas::detalle);
        if (corrida.isEmpty() || corrida.get().resultados().isEmpty()) {
            return new Control(Money.CERO, cxc, Money.CERO, diferencias, false);
        }
        ResultadosDeCorrida resultados = corrida.get().resultados().get();
        Money banco = resultados.monto(ResultadosDeCorrida.TOTAL);
        Money resto = Money.CERO;
        List<Long> insumos = corrida.get().insumos().stream()
                .map(insumo -> insumo.archivoId())
                .toList();
        for (Map.Entry<String, Recuento> estado :
                vouchers.recuentoPorEstado(insumos).entrySet()) {
            if (!CONCILIADA.equals(estado.getKey())) {
                resto = resto.mas(estado.getValue().monto());
            }
        }
        return new Control(
                banco, cxc, resto, diferencias, banco.compareTo(cxc.mas(resto).mas(diferencias)) == 0);
    }

    /** Un archivo al ERP del corte, con su estado (EST-07; AP-228). */
    public record ExportacionDelCorte(
            long id,
            UUID grupo,
            long corteId,
            String plantilla,
            String nombre,
            LocalDate fechaContable,
            int totalLineas,
            Money totalValor,
            String hash,
            String estado,
            OffsetDateTime generadaAt,
            Optional<String> numeroDocumentoErp,
            Optional<OffsetDateTime> contabilizadoAt,
            Optional<String> errorDetalle) {}

    @Transactional(readOnly = true)
    public List<ExportacionDelCorte> lista(Optional<Long> corteId, Optional<Long> bancoId, Optional<String> estado) {
        return exportaciones.lista(corteId.orElse(null), bancoId.orElse(null), estado.orElse(null)).stream()
                .map(this::delCorte)
                .toList();
    }

    @Transactional(readOnly = true)
    public Optional<ExportacionDelCorte> porId(long id) {
        return exportaciones.listadaPorId(id).map(this::delCorte);
    }

    /** EST-07: generado pasa a entregado (OPA-043). */
    @Transactional
    public String marcarEntregada(long id) {
        existente(id);
        if (!exportaciones.cambiarEstado(id, List.of("GENERADA"), "DEPOSITADA")) {
            throw transicion(id, "entregado");
        }
        LOG.info("Exportación {} entregada (RLG-07)", id);
        return "DEPOSITADA";
    }

    /** EST-07: entregado pasa a contabilizado con su documento; sus vales quedan contabilizados (OPA-044; AP-228). */
    @Transactional
    public String registrarDocumento(long id, String numeroDocumento, LocalDate fechaImportacion, long usuarioId) {
        existente(id);
        if (!exportaciones.contabilizar(id, numeroDocumento, reloj.ahora().atOffset(ZoneOffset.UTC))) {
            throw transicion(id, "contabilizado");
        }
        enTrozos(exportaciones.valesDe(id), estados::contabilizar);
        auditoria.registrar(
                usuarioId,
                "DOCUMENTO_ERP_REGISTRADO",
                TABLA,
                id,
                Map.of("numero_documento_erp", numeroDocumento, "fecha_importacion", fechaImportacion.toString()));
        LOG.info("Exportación {} registrada en el ERP (RLG-07)", id);
        return "CONTABILIZADA";
    }

    /** EST-07: entregado pasa a rechazado por el ERP, con su motivo (OPA-045). */
    @Transactional
    public String marcarRechazada(long id, String errorDetalle) {
        existente(id);
        if (!exportaciones.rechazar(id, errorDetalle)) {
            throw transicion(id, "rechazado");
        }
        return "FALLIDA";
    }

    /**
     * EST-07: generado, entregado o rechazado pasa a anulado (OPA-046; AP-228): sus líneas dejan de contar y sus vales
     * vuelven a estar por exportar. Uno contabilizado no se anula.
     */
    @Transactional
    public String anular(long id, String motivo, long usuarioId) {
        ExportacionDelCorte exportacion = existente(id);
        CorteDeBanco corte = cortes.porId(exportacion.corteId()).orElseThrow();
        if (!CORTE_ABIERTO.equals(corte.estado())) {
            throw new ExportacionNoValida(
                    Motivo.CORTE_NO_ABIERTO, "El corte " + corte.id() + " está " + corte.estado());
        }
        List<Long> vales = exportaciones.valesDe(id);
        if (!exportaciones.cambiarEstado(id, List.of("GENERADA", "DEPOSITADA", "FALLIDA"), "ANULADA")) {
            throw transicion(id, "anulado");
        }
        exportaciones.anularDetalle(id);
        enTrozos(vales, estados::devolverAConciliados);
        auditoria.registrar(usuarioId, "EXPORT_ANULADA", TABLA, id, Map.of("motivo", motivo));
        return "ANULADA";
    }

    private ExportacionDelCorte existente(long id) {
        return porId(id)
                .orElseThrow(() ->
                        new ExportacionNoValida(Motivo.EXPORTACION_INEXISTENTE, "No existe la exportación " + id));
    }

    private ExportacionNoValida transicion(long id, String hacia) {
        String estado = porId(id).map(ExportacionDelCorte::estado).orElse("desconocido");
        return new ExportacionNoValida(
                Motivo.TRANSICION_NO_PERMITIDA,
                "La exportación " + id + " está " + estado + ": no puede pasar a " + hacia + " (EST-07)");
    }

    private ExportacionDelCorte delCorte(ExportacionRepository.ExportacionListada fila) {
        String banco = catalogos.codigoDeBanco(fila.bancoId()).orElse("banco-" + fila.bancoId());
        String nombre = cortes.porId(fila.corteId())
                .map(corte -> nombre(banco, corte, fila.fechaContable()))
                .orElse(PLANTILLA_CXC.toLowerCase(Locale.ROOT) + "-" + fila.id() + ".csv");
        return new ExportacionDelCorte(
                fila.id(),
                fila.grupo(),
                fila.corteId(),
                fila.plantilla(),
                nombre,
                fila.fechaContable(),
                fila.totalLineas(),
                Money.exacto(fila.totalValor()),
                fila.hash(),
                fila.estado(),
                fila.generadaAt(),
                Optional.ofNullable(fila.numeroDocumentoErp()),
                Optional.ofNullable(fila.contabilizadoAt()),
                Optional.ofNullable(fila.errorDetalle()));
    }

    /**
     * TRX-16: los bytes exactos del archivo generado, si su huella sigue siendo la que se registró, y la auditoría de la
     * descarga antes de entregarlos.
     *
     * @throws ExportacionNoValida si no existe
     * @throws IllegalStateException si el archivo guardado ya no coincide con su huella
     */
    @Transactional
    public Descarga descargar(long exportacionId, long usuarioId) {
        ExportacionFila exportacion = exportaciones
                .porId(exportacionId)
                .orElseThrow(() -> new ExportacionNoValida(
                        Motivo.EXPORTACION_INEXISTENTE, "No existe el archivo al ERP " + exportacionId));
        byte[] contenido = leer(exportacion.ruta());
        if (!sha256(contenido).equals(exportacion.hash())) {
            throw new IllegalStateException("El archivo al ERP " + exportacionId + " no coincide con su huella");
        }
        CorteDeBanco corte = cortes.porId(exportacion.corteId()).orElseThrow();
        String banco = catalogos.codigoDeBanco(corte.bancoId()).orElseThrow();
        auditoria.registrar(usuarioId, "CSV_DESCARGADO", TABLA, exportacionId, Map.of("hash", exportacion.hash()));
        return new Descarga(nombre(banco, corte, exportacion.fechaContable()), contenido, exportacion.hash());
    }

    /** Una regla de la validación previa (VF-31 a VF-38) y si se cumple; con su motivo, para no generar. */
    record Comprobacion(String regla, Motivo motivo, boolean ok, String detalle) {}

    /** La primera regla que no se cumple impide generar (FLN-10 p. 2). */
    private void comprobarQueSePuedeExportar(Solicitud solicitud, CorteDeBanco corte) {
        comprobaciones(solicitud, corte).stream()
                .filter(comprobacion -> !comprobacion.ok())
                .findFirst()
                .ifPresent(comprobacion -> {
                    throw new ExportacionNoValida(comprobacion.motivo(), comprobacion.detalle());
                });
    }

    /** Las reglas de la validación previa, en el orden en que se comprueban al generar. */
    private List<Comprobacion> comprobaciones(Solicitud solicitud, CorteDeBanco corte) {
        List<Comprobacion> comprobaciones = new ArrayList<>();
        comprobaciones.add(new Comprobacion(
                "PLANTILLA",
                Motivo.PLANTILLA_NO_SOPORTADA,
                solicitud.plantillas().equals(List.of(PLANTILLA_CXC)),
                "Por ahora solo se genera la plantilla " + PLANTILLA_CXC + " de cuentas por cobrar; la de otras"
                        + " cuentas por pagar espera su formato en BC (AP-228)"));
        comprobaciones.add(new Comprobacion(
                "CORTE_ABIERTO",
                Motivo.CORTE_NO_ABIERTO,
                CORTE_ABIERTO.equals(corte.estado()),
                "El corte " + corte.id() + " está " + corte.estado()));
        comprobaciones.add(new Comprobacion(
                "SIN_CORRIDA_EN_CURSO",
                Motivo.CORRIDA_EN_CURSO,
                !corridas.hayEnEjecucion(corte.id()),
                "Hay una corrida en ejecución en el corte: espere a que termine"));
        Optional<UltimaCorrida> corrida = corridas.ultimaCompletada(corte.id());
        EtapasDelCorte etapas = corridas.etapas(corte.id());
        comprobaciones.add(new Comprobacion(
                "CORRIDA_COMPLETADA",
                Motivo.SIN_CORRIDA_COMPLETADA,
                corrida.isPresent() && etapas.conciliada(),
                corrida.isPresent()
                        ? "El corte se volvió a preparar después de su última conciliación: concílielo antes de"
                                + " exportar (AP-293)"
                        : "El corte no tiene ninguna corrida completada"));
        comprobaciones.add(new Comprobacion(
                "BANCO_LISTO",
                Motivo.BANCO_PENDIENTE,
                etapas.pendienteDelBanco().isEmpty(),
                etapas.pendienteDelBanco().orElse("El banco está decidido")
                        + ". El archivo solo lleva lo que el banco pagó (AP-293)"));
        comprobaciones.add(new Comprobacion(
                "CORRIDA_CUADRA",
                Motivo.CORRIDA_NO_CUADRA,
                corrida.map(UltimaCorrida::cuadra).orElse(false),
                corrida.map(ultima -> "La corrida " + ultima.id() + " no cuadra: no se genera el archivo al ERP"
                                + " (CA-024-02)")
                        .orElse("Sin corrida completada no se sabe si cuadra")));
        long abiertos = errores.abiertosDelCorte(corte.id());
        comprobaciones.add(new Comprobacion(
                "ERRORES_ABIERTOS",
                Motivo.ERRORES_ABIERTOS,
                abiertos == 0 || solicitud.confirmarParcial(),
                "El corte tiene " + abiertos
                        + " errores abiertos: para exportar solo lo conciliado, confirme la exportación parcial"));
        return comprobaciones;
    }

    private static PlantillaContable plantillaCxc(PackDesplegado pack) {
        return pack.pack().plantillasContables().stream()
                .filter(plantilla -> TIPO_CXC.equals(plantilla.tipo()))
                .findFirst()
                .orElseThrow(() -> new ExportacionNoValida(
                        Motivo.SIN_PACK, "El pack no tiene la plantilla de cuentas por cobrar"));
    }

    /** Las líneas del archivo que da un vale: una, o una por cada línea de una partida en varias líneas (AP-364). */
    private record LineasDelVale(long valeId, List<Map<String, Valor>> lineas) {}

    private static List<Map<String, Valor>> todas(List<LineasDelVale> delVale) {
        return delVale.stream().flatMap(vale -> vale.lineas().stream()).toList();
    }

    /**
     * Los campos de cada línea: las llaves, el asiento y la cuenta de la cuenta por cobrar del cruce, como están en BC;
     * el valor del vale y la fecha contable elegida (AP-192). El vale de una partida en varias líneas da una línea por
     * cada una, con su importe: BC cierra cada partida, y entre todas suman el valor del vale (AP-364). El vale con una
     * diferencia aceptada lleva el importe que eligió la analista: el suyo o el de la cuenta por cobrar (AP-367).
     */
    private List<LineasDelVale> lineas(List<VoucherDeCorrida> conciliados, LocalDate fechaContable) {
        List<Long> vales = conciliados.stream().map(VoucherDeCorrida::id).toList();
        Map<Long, List<Long>> partidasDelVoucher = new HashMap<>();
        enTrozos(vales, trozo -> partidasDelVoucher.putAll(cruces.partidaDeCadaVoucher(trozo)));
        Set<Long> conImporteDeAx = new HashSet<>();
        enTrozos(vales, trozo -> conImporteDeAx.addAll(cruces.conImporteDeAx(trozo)));
        List<Long> ids =
                partidasDelVoucher.values().stream().flatMap(List::stream).toList();
        Map<Long, PartidaParaExportar> partidas = new HashMap<>();
        enTrozos(ids, trozo -> partidas.putAll(ingesta.partidasParaExportar(trozo)));
        List<Long> conSuImporte = partidasDelVoucher.entrySet().stream()
                .filter(vale -> vale.getValue().size() > 1 || conImporteDeAx.contains(vale.getKey()))
                .flatMap(vale -> vale.getValue().stream())
                .toList();
        Map<Long, Money> importes = new HashMap<>();
        enTrozos(conSuImporte, trozo -> importes.putAll(ingesta.valoresDePartidas(trozo)));
        List<LineasDelVale> lineas = new ArrayList<>();
        for (VoucherDeCorrida voucher : conciliados) {
            List<Long> suyas = partidasDelVoucher.getOrDefault(voucher.id(), List.of());
            if (suyas.isEmpty()) {
                throw new IllegalStateException("El vale " + voucher.id() + " está conciliado sin cruce vivo");
            }
            boolean delVale = suyas.size() == 1 && !conImporteDeAx.contains(voucher.id());
            List<Map<String, Valor>> delVoucher = new ArrayList<>();
            for (long partidaId : suyas) {
                PartidaParaExportar partida = partidas.get(partidaId);
                Money valor = delVale ? voucher.valor() : importes.get(partidaId);
                if (partida == null || valor == null) {
                    throw new IllegalStateException(
                            "La cuenta por cobrar " + partidaId + " del vale " + voucher.id() + " no existe");
                }
                Map<String, Valor> campos = new HashMap<>();
                campos.put("lote", Valor.texto(partida.lote()));
                campos.put("voucher", Valor.texto(partida.voucher()));
                campos.put("asiento", Valor.texto(partida.asiento()));
                campos.put("cuenta_liquidador_ruc", Valor.texto(partida.cuenta()));
                campos.put(CAMPO_DE_VALOR, Valor.numero(valor.valor()));
                campos.put("fecha_contable", Valor.fecha(fechaContable));
                delVoucher.add(campos);
            }
            lineas.add(new LineasDelVale(voucher.id(), List.copyOf(delVoucher)));
        }
        return lineas;
    }

    private ArchivoAlmacenado guardarYReleer(
            ArchivoContable.Serializado archivo, PlantillaContable plantilla, FormatoCsv formato) {
        byte[] bytes = archivo.contenido().getBytes(StandardCharsets.UTF_8);
        ArchivoAlmacenado guardado = almacen.guardar(new ByteArrayInputStream(bytes), bytes.length);
        try {
            ArchivoContable.releer(
                    new String(leer(guardado.ruta()), StandardCharsets.UTF_8),
                    plantilla,
                    formato,
                    CAMPO_DE_VALOR,
                    archivo.totalLineas(),
                    archivo.totalValor());
        } catch (ArchivoNoValido e) {
            throw new ExportacionNoValida(Motivo.ARCHIVO_NO_VALIDO, e.getMessage());
        }
        return guardado;
    }

    private byte[] leer(String ruta) {
        try (InputStream contenido = almacen.abrir(ruta)) {
            return contenido.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String nombre(String banco, CorteDeBanco corte, LocalDate fechaContable) {
        return PLANTILLA_CXC.toLowerCase(Locale.ROOT) + "-" + banco + "-" + corte.fechaDesde() + "-" + fechaContable
                + ".csv";
    }

    private static String sha256(byte[] contenido) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(contenido));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("La JVM no tiene SHA-256", e);
        }
    }

    private static <T> void enTrozos(List<T> elementos, Consumer<List<T>> accion) {
        for (int desde = 0; desde < elementos.size(); desde += IDS_POR_CONSULTA) {
            accion.accept(elementos.subList(desde, Math.min(desde + IDS_POR_CONSULTA, elementos.size())));
        }
    }
}
