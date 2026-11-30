package com.veris.conciliacion.batch.aplicacion.exportacion;

import com.veris.conciliacion.batch.aplicacion.auditoria.AuditoriaService;
import com.veris.conciliacion.batch.aplicacion.catalogos.CatalogoQueryService;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService;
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
import com.veris.conciliacion.core.exporterp.ArchivoContable;
import com.veris.conciliacion.core.exporterp.ArchivoNoValido;
import com.veris.conciliacion.core.exporterp.FormatoCsv;
import com.veris.conciliacion.core.exporterp.PlantillaContable;
import com.veris.conciliacion.core.expresiones.Valor;
import com.veris.conciliacion.core.puertos.AlmacenArchivos;
import com.veris.conciliacion.core.puertos.AlmacenArchivos.ArchivoAlmacenado;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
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

    private static final String TIPO_CXC = "cxc";
    private static final String TABLA = "exportaciones_erp";
    private static final String CORTE_ABIERTO = "ABIERTO";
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
            AuditoriaService auditoria) {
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
                    "El corte no tiene vouchers conciliados por exportar: los que había ya se"
                            + " exportaron (CA-043-04)");
        }
        List<Map<String, Valor>> lineas = lineas(conciliados, solicitud.fechaContable());
        ArchivoContable.Serializado archivo;
        try {
            archivo = ArchivoContable.serializar(plantilla, formato, lineas, CAMPO_DE_VALOR);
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
        List<LineaNueva> detalle = new ArrayList<>();
        for (int i = 0; i < conciliados.size(); i++) {
            detalle.add(new LineaNueva(
                    conciliados.get(i).id(),
                    i + 1,
                    JSON.writeValueAsString(archivo.lineas().get(i))));
        }
        try {
            exportaciones.insertarDetalle(id, detalle);
        } catch (DuplicateKeyException e) {
            throw new ExportacionNoValida(
                    Motivo.NADA_POR_EXPORTAR, "Otro archivo ya incluye alguno de estos vouchers (VF-36)");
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

    private void comprobarQueSePuedeExportar(Solicitud solicitud, CorteDeBanco corte) {
        if (!solicitud.plantillas().equals(List.of(PLANTILLA_CXC))) {
            throw new ExportacionNoValida(
                    Motivo.PLANTILLA_NO_SOPORTADA,
                    "Para el 04-dic solo se genera la plantilla " + PLANTILLA_CXC + " de cuentas por cobrar (AP-192)");
        }
        if (!CORTE_ABIERTO.equals(corte.estado())) {
            throw new ExportacionNoValida(
                    Motivo.CORTE_NO_ABIERTO, "El corte " + corte.id() + " está " + corte.estado());
        }
        if (corridas.hayEnEjecucion(corte.id())) {
            throw new ExportacionNoValida(
                    Motivo.CORRIDA_EN_CURSO, "Hay una corrida en ejecución en el corte: espere a que termine");
        }
        UltimaCorrida corrida = corridas.ultimaCompletada(corte.id())
                .orElseThrow(() -> new ExportacionNoValida(
                        Motivo.SIN_CORRIDA_COMPLETADA, "El corte no tiene ninguna corrida completada"));
        if (!corrida.cuadra()) {
            throw new ExportacionNoValida(
                    Motivo.CORRIDA_NO_CUADRA,
                    "La corrida " + corrida.id() + " no cuadra: no se genera el archivo al ERP (CA-024-02)");
        }
        long abiertos = errores.abiertosDelCorte(corte.id());
        if (abiertos > 0 && !solicitud.confirmarParcial()) {
            throw new ExportacionNoValida(
                    Motivo.ERRORES_ABIERTOS,
                    "El corte tiene " + abiertos
                            + " errores abiertos: para exportar solo lo conciliado, confirme la exportación parcial");
        }
    }

    private static PlantillaContable plantillaCxc(PackDesplegado pack) {
        return pack.pack().plantillasContables().stream()
                .filter(plantilla -> TIPO_CXC.equals(plantilla.tipo()))
                .findFirst()
                .orElseThrow(() -> new ExportacionNoValida(
                        Motivo.SIN_PACK, "El pack no tiene la plantilla de cuentas por cobrar"));
    }

    /**
     * Los campos de cada línea: las llaves, el asiento y la cuenta de la cuenta por cobrar del cruce, como están en BC;
     * el valor del vale y la fecha contable elegida (AP-192).
     */
    private List<Map<String, Valor>> lineas(List<VoucherDeCorrida> conciliados, LocalDate fechaContable) {
        Map<Long, Long> partidaDelVoucher = new HashMap<>();
        enTrozos(
                conciliados.stream().map(VoucherDeCorrida::id).toList(),
                trozo -> partidaDelVoucher.putAll(cruces.partidaDeCadaVoucher(trozo)));
        Map<Long, PartidaParaExportar> partidas = new HashMap<>();
        enTrozos(
                List.copyOf(partidaDelVoucher.values()), trozo -> partidas.putAll(ingesta.partidasParaExportar(trozo)));
        List<Map<String, Valor>> lineas = new ArrayList<>();
        for (VoucherDeCorrida voucher : conciliados) {
            PartidaParaExportar partida = partidas.get(partidaDelVoucher.get(voucher.id()));
            if (partida == null) {
                throw new IllegalStateException("El voucher " + voucher.id() + " está conciliado sin cruce vivo");
            }
            Map<String, Valor> campos = new HashMap<>();
            campos.put("lote", Valor.texto(partida.lote()));
            campos.put("voucher", Valor.texto(partida.voucher()));
            campos.put("asiento", Valor.texto(partida.asiento()));
            campos.put("cuenta_liquidador_ruc", Valor.texto(partida.cuenta()));
            campos.put(CAMPO_DE_VALOR, Valor.numero(voucher.valor().valor()));
            campos.put("fecha_contable", Valor.fecha(fechaContable));
            lineas.add(campos);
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
