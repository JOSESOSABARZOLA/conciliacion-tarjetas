package com.veris.conciliacion.batch.aplicacion.ingesta;

import com.veris.conciliacion.batch.persistencia.ingesta.ArchivoIngestado;
import com.veris.conciliacion.batch.persistencia.ingesta.ArchivoIngestadoRepository;
import com.veris.conciliacion.batch.persistencia.ingesta.PartidaAbiertaErpRepository;
import com.veris.conciliacion.core.canonical.Money;
import com.veris.conciliacion.core.control.Recuento;
import com.veris.conciliacion.core.matching.LlaveDeCruce;
import com.veris.conciliacion.core.matching.PartidaCandidata;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Consultas de los archivos ingresados y de las cuentas por cobrar del reporte de BC. Solo lee. */
@Service
public class IngestaQueryService {

    static final String CORTE = "corte_id";
    static final String REGISTROS = "registros";
    static final String DECLARADO = "declarado";
    /** El importe del total que declara el banco: el de la ecuación de control (AP-191, decisión 6). */
    static final String IMPORTE_DECLARADO = "valor_total";

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String TIPO_REPORTE_ERP = "PARTIDAS_ABIERTAS_ERP";

    private final ArchivoIngestadoRepository archivos;
    private final PartidaAbiertaErpRepository partidas;

    public IngestaQueryService(ArchivoIngestadoRepository archivos, PartidaAbiertaErpRepository partidas) {
        this.archivos = archivos;
        this.partidas = partidas;
    }

    /** Una carga terminada del reporte de BC. */
    public record CargaDelReporte(long archivoId, OffsetDateTime procesadaAt) {}

    /**
     * Lo que declaran los archivos del banco, para la ecuación de control.
     *
     * @param total las filas de detalle y la suma de sus totales declarados
     * @param excluidas las filas excluidas por los filtros, que no suman (DIN-10)
     * @param sinDeclarar los archivos validados sin el total declarado: su total no se conoce
     */
    public record TotalesDeclarados(Recuento total, Recuento excluidas, List<Long> sinDeclarar) {}

    /**
     * Los Excel de liquidación de un banco en un corte que esperan su corrida (AP-191): los validados y los de una
     * corrida que falló, que una nueva retoma.
     */
    @Transactional(readOnly = true)
    public List<Long> insumosDelCorte(long bancoId, long corteId) {
        return archivos.insumosDelCorte(bancoId, corteId).stream()
                .map(ArchivoIngestado::getId)
                .toList();
    }

    /** Una carga del reporte de BC, si terminó. */
    @Transactional(readOnly = true)
    public Optional<CargaDelReporte> cargaDelReporte(long archivoId) {
        return archivos.findById(archivoId)
                .filter(carga -> carga.getProcesadoAt() != null)
                .map(carga -> new CargaDelReporte(carga.getId(), carga.getProcesadoAt()));
    }

    @Transactional(readOnly = true)
    public Optional<CargaDelReporte> ultimaCargaDelReporte() {
        return archivos.ultimaCargaDelReporte()
                .map(carga -> new CargaDelReporte(carga.getId(), carga.getProcesadoAt()));
    }

    /** El nombre con que llegó cada archivo, por su id. */
    @Transactional(readOnly = true)
    public Map<Long, String> nombres(List<Long> ids) {
        Map<Long, String> nombres = new LinkedHashMap<>();
        archivos.findByIdInOrderById(ids).forEach(archivo -> nombres.put(archivo.getId(), archivo.getNombreOriginal()));
        return nombres;
    }

    /**
     * Las cuentas por cobrar de identidad única de una carga, con las llaves que pide el liquidador (DEC-006).
     *
     * @param llaves los campos canónicos de la llave exacta, en el orden del pack
     * @throws IllegalArgumentException si una llave no es una columna de las cuentas por cobrar
     */
    @Transactional(readOnly = true)
    public List<PartidaCandidata> partidasDeLaCarga(long cargaId, List<String> llaves) {
        llaves.stream()
                .filter(llave -> !PartidaAbiertaErpRepository.COLUMNAS_DE_LLAVE.contains(llave))
                .findFirst()
                .ifPresent(llave -> {
                    throw new IllegalArgumentException(
                            "La llave " + llave + " no es una columna de la cuenta por cobrar");
                });
        return partidas.unicasDeLaCarga(cargaId).stream()
                .map(partida -> new PartidaCandidata(
                        partida.id(),
                        partida.identidadHash(),
                        LlaveDeCruce.de(
                                llaves.stream().map(partida.llaves()::get).toList()),
                        Money.exacto(partida.valor())))
                .toList();
    }

    /**
     * Lo que el archivo al ERP necesita de una cuenta por cobrar: sus llaves como están en BC, su asiento y su cuenta.
     */
    public record PartidaParaExportar(String lote, String voucher, String asiento, String cuenta) {}

    /** Lo que el archivo al ERP necesita de unas cuentas por cobrar, por su id. */
    @Transactional(readOnly = true)
    public Map<Long, PartidaParaExportar> partidasParaExportar(List<Long> ids) {
        Map<Long, PartidaParaExportar> porId = new LinkedHashMap<>();
        partidas.paraExportar(ids)
                .forEach(partida -> porId.put(
                        partida.id(),
                        new PartidaParaExportar(
                                partida.lote(), partida.voucher(), partida.asiento(), partida.cuenta())));
        return porId;
    }

    /**
     * Cómo quedó un archivo tras recibirlo y validarlo: su estado, el motivo si se rechazó, y sus registros y su monto.
     * Los de una liquidación son los que declara el liquidador; los del reporte del ERP, los de su carga.
     */
    public record ResumenDelArchivo(
            long id, String tipo, String estado, String errorDetalle, long totalRegistros, Money totalMonto) {}

    @Transactional(readOnly = true)
    public Optional<ResumenDelArchivo> resumen(long archivoId) {
        return archivos.findById(archivoId).map(archivo -> {
            Recuento totales = totales(archivo);
            return new ResumenDelArchivo(
                    archivo.getId(),
                    archivo.getTipo(),
                    archivo.getEstado(),
                    archivo.getErrorDetalle(),
                    totales.conteo(),
                    totales.monto());
        });
    }

    private Recuento totales(ArchivoIngestado archivo) {
        if (TIPO_REPORTE_ERP.equals(archivo.getTipo())) {
            PartidaAbiertaErpRepository.ResumenDeCarga carga = partidas.resumen(archivo.getId());
            return new Recuento(carga.partidas(), Money.exacto(carga.monto()));
        }
        List<Long> hijos = archivos.findByArchivoPadreIdOrderById(archivo.getId()).stream()
                .map(ArchivoIngestado::getId)
                .toList();
        return declarados(hijos.isEmpty() ? List.of(archivo.getId()) : hijos).total();
    }

    /** Lo que se muestra de un archivo recibido. */
    public record DescripcionDeArchivo(
            long archivoId, String nombre, String tipo, String hash, OffsetDateTime recibidoAt) {}

    @Transactional(readOnly = true)
    public List<DescripcionDeArchivo> descripciones(List<Long> ids) {
        return archivos.findByIdInOrderById(ids).stream()
                .map(archivo -> new DescripcionDeArchivo(
                        archivo.getId(),
                        archivo.getNombreOriginal(),
                        archivo.getTipo(),
                        archivo.getHashSha256(),
                        archivo.getRecibidoAt()))
                .toList();
    }

    /** El valor de unas cuentas por cobrar del reporte del ERP, por su id. */
    @Transactional(readOnly = true)
    public Map<Long, Money> valoresDePartidas(List<Long> ids) {
        Map<Long, Money> valores = new LinkedHashMap<>();
        partidas.valores(ids).forEach((id, valor) -> valores.put(id, Money.exacto(valor)));
        return valores;
    }

    /** Lo que declaran unos archivos, sumado, según lo que anotó su validación (AP-191, decisión 6). */
    @Transactional(readOnly = true)
    public TotalesDeclarados declarados(List<Long> ids) {
        Recuento total = Recuento.CERO;
        Recuento excluidas = Recuento.CERO;
        List<Long> sinDeclarar = new ArrayList<>();
        for (ArchivoIngestado archivo : archivos.findByIdInOrderById(ids)) {
            JsonNode registros = archivo.getMetadatos() == null
                    ? JSON.createObjectNode()
                    : JSON.readTree(archivo.getMetadatos()).path(REGISTROS);
            JsonNode declarado = registros.path(DECLARADO);
            if (declarado.isObject()
                    && declarado.path("importes").path(IMPORTE_DECLARADO).isString()) {
                total = total.mas(new Recuento(
                        declarado.path("registros").asLong(),
                        Money.de(declarado
                                .path("importes")
                                .path(IMPORTE_DECLARADO)
                                .stringValue())));
            } else {
                sinDeclarar.add(archivo.getId());
            }
            long excluidosDelArchivo = 0;
            for (JsonNode cuantos : registros.path("excluidos")) {
                excluidosDelArchivo += cuantos.asLong();
            }
            excluidas = excluidas.mas(new Recuento(excluidosDelArchivo, Money.CERO));
        }
        return new TotalesDeclarados(total, excluidas, sinDeclarar);
    }

    /**
     * Un Excel de liquidación validado que espera su normalización.
     *
     * @param corteId el corte que se le aseguró al validarlo (AP-188)
     * @param finDelCorte el último día de ese corte
     */
    public record ArchivoParaNormalizar(
            long archivoId,
            long bancoId,
            long bankPackId,
            long corteId,
            LocalDate finDelCorte,
            String rutaAlmacen,
            String nombre) {}

    /**
     * Los Excel de liquidación de un archivo que esperan su normalización en la corrida: él mismo o, si es un ZIP, sus
     * archivos hijos. Uno ya normalizado no vuelve a salir.
     */
    @Transactional(readOnly = true)
    public List<ArchivoParaNormalizar> paraNormalizar(long archivoId) {
        ArchivoIngestado archivo = archivos.findById(archivoId)
                .orElseThrow(() -> new IllegalArgumentException("No existe el archivo " + archivoId));
        List<ArchivoIngestado> hijos = archivos.findByArchivoPadreIdOrderById(archivoId);
        return (hijos.isEmpty() ? List.of(archivo) : hijos)
                .stream()
                        .map(IngestaQueryService::paraNormalizar)
                        .flatMap(Optional::stream)
                        .toList();
    }

    private static Optional<ArchivoParaNormalizar> paraNormalizar(ArchivoIngestado archivo) {
        boolean enEspera = EstadoArchivo.VALIDADO.name().equals(archivo.getEstado())
                || EstadoArchivo.PROCESANDO.name().equals(archivo.getEstado());
        boolean pendiente = enEspera
                && TipoInsumo.LIQUIDACION.name().equals(archivo.getTipo())
                && archivo.getTotalRegistros() == null
                && archivo.getMetadatos() != null;
        if (!pendiente) {
            return Optional.empty();
        }
        JsonNode metadatos = JSON.readTree(archivo.getMetadatos());
        JsonNode corte = metadatos.path(CORTE);
        JsonNode hasta = metadatos.path("corte").path("hasta");
        if (!corte.isNumber() || !hasta.isString()) {
            return Optional.empty();
        }
        return Optional.of(new ArchivoParaNormalizar(
                archivo.getId(),
                archivo.getBancoId(),
                archivo.getBankPackId(),
                corte.longValue(),
                LocalDate.parse(hasta.stringValue()),
                archivo.getRutaAlmacen(),
                archivo.getNombreOriginal()));
    }
}
