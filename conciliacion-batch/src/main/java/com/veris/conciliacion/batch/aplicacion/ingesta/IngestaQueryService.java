package com.veris.conciliacion.batch.aplicacion.ingesta;

import com.veris.conciliacion.batch.persistencia.ingesta.ArchivoConsultaRepository;
import com.veris.conciliacion.batch.persistencia.ingesta.ArchivoConsultaRepository.FilaDeArchivo;
import com.veris.conciliacion.batch.persistencia.ingesta.ArchivoIngestado;
import com.veris.conciliacion.batch.persistencia.ingesta.ArchivoIngestadoRepository;
import com.veris.conciliacion.batch.persistencia.ingesta.PartidaAbiertaErpRepository;
import com.veris.conciliacion.batch.persistencia.ingesta.PartidaEstadoCuentaRepository;
import com.veris.conciliacion.core.canonical.Money;
import com.veris.conciliacion.core.control.Recuento;
import com.veris.conciliacion.core.matching.PartidaCandidata;
import com.veris.conciliacion.core.puertos.AlmacenArchivos;
import com.veris.conciliacion.core.puertos.Reloj;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Consultas de los archivos ingresados y de las cuentas por cobrar del reporte de BC. Solo lee. */
@Service
public class IngestaQueryService {

    static final String CORTE = "corte_id";
    /** En los metadatos de una liquidación, que se volvió a validar con otro pack al lanzar una corrida (AP-282). */
    static final String REVALIDACION = "revalidacion";

    /** En los metadatos de un ZIP, lo que traía; y en cada uno, el archivo con que quedó registrado. */
    static final String MIEMBROS = "miembros";

    static final String ARCHIVO_DEL_MIEMBRO = "archivo_id";

    static final String REGISTROS = "registros";
    static final String DECLARADO = "declarado";
    /** Los importes de los vales que rechazó el liquidador y que no suma en sus totales, aunque los liste (AP-409). */
    static final String RECHAZADOS = "rechazados";
    /** El importe del total que declara el banco: el de la ecuación de control (AP-191, decisión 6). */
    static final String IMPORTE_DECLARADO = "valor_total";

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String TIPO_REPORTE_ERP = "PARTIDAS_ABIERTAS_ERP";

    private final ArchivoIngestadoRepository archivos;
    private final PartidaAbiertaErpRepository partidas;
    private final ArchivoConsultaRepository consulta;
    private final AlmacenArchivos almacen;
    private final PartidaEstadoCuentaRepository movimientosBancarios;

    public IngestaQueryService(
            ArchivoIngestadoRepository archivos,
            PartidaAbiertaErpRepository partidas,
            ArchivoConsultaRepository consulta,
            AlmacenArchivos almacen,
            PartidaEstadoCuentaRepository movimientosBancarios) {
        this.archivos = archivos;
        this.partidas = partidas;
        this.consulta = consulta;
        this.almacen = almacen;
        this.movimientosBancarios = movimientosBancarios;
    }

    /** Un archivo de la lista del panel (SCR-003): lo que dice la tabla, sin la ruta del almacén ni los metadatos. */
    public record ArchivoRecibido(
            long id,
            Optional<Long> bancoId,
            Optional<Long> bankPackId,
            String tipo,
            String origen,
            Optional<Long> descargaRpaId,
            String nombreOriginal,
            String hashSha256,
            long tamanoBytes,
            Optional<Long> archivoPadreId,
            String estado,
            Optional<String> errorDetalle,
            Optional<Integer> totalRegistros,
            Optional<Money> totalMonto,
            OffsetDateTime recibidoAt,
            Optional<OffsetDateTime> procesadoAt,
            long cargadoPorId) {}

    /** Los filtros de la lista; las fechas son días de recepción en el huso de Ecuador, los dos incluidos. */
    public record FiltrosDeArchivos(
            Optional<Long> bancoId,
            Optional<String> tipo,
            Optional<String> origen,
            Optional<String> estado,
            Optional<LocalDate> desde,
            Optional<LocalDate> hasta) {}

    /** Los órdenes de la lista; cada uno corresponde a uno del repositorio con el mismo nombre. */
    public enum OrdenDeArchivos {
        RECIBIDO_DESC,
        RECIBIDO_ASC,
        NOMBRE_ASC,
        NOMBRE_DESC,
        ESTADO_ASC,
        ESTADO_DESC
    }

    public record PaginaDeArchivos(
            List<ArchivoRecibido> contenido, int pagina, int tamano, long totalElementos, int totalPaginas) {}

    @Transactional(readOnly = true)
    public PaginaDeArchivos archivos(FiltrosDeArchivos filtros, OrdenDeArchivos orden, int pagina, int tamano) {
        ArchivoConsultaRepository.Filtros sql = new ArchivoConsultaRepository.Filtros(
                filtros.bancoId().orElse(null),
                filtros.tipo().orElse(null),
                filtros.origen().orElse(null),
                filtros.estado().orElse(null),
                filtros.desde()
                        .map(dia -> dia.atStartOfDay(Reloj.ZONA_NEGOCIO).toOffsetDateTime())
                        .orElse(null),
                filtros.hasta()
                        .map(dia ->
                                dia.plusDays(1).atStartOfDay(Reloj.ZONA_NEGOCIO).toOffsetDateTime())
                        .orElse(null));
        long total = consulta.contar(sql);
        ArchivoConsultaRepository.Orden enSql = ArchivoConsultaRepository.Orden.valueOf(orden.name());
        List<ArchivoRecibido> contenido = consulta.pagina(sql, enSql, (long) pagina * tamano, tamano).stream()
                .map(IngestaQueryService::recibido)
                .toList();
        return new PaginaDeArchivos(contenido, pagina, tamano, total, (int) ((total + tamano - 1) / tamano));
    }

    @Transactional(readOnly = true)
    public Optional<ArchivoRecibido> archivo(long id) {
        return consulta.porId(id).map(IngestaQueryService::recibido);
    }

    /**
     * Copia el archivo tal como llegó, desde el almacén, para descargarlo (SCR-004).
     *
     * @throws java.util.NoSuchElementException si no existe
     */
    public void copiarContenido(long id, OutputStream salida) throws IOException {
        String ruta = archivos.findById(id)
                .orElseThrow(() -> new java.util.NoSuchElementException("No existe el archivo " + id))
                .getRutaAlmacen();
        try (InputStream contenido = almacen.abrir(ruta)) {
            contenido.transferTo(salida);
        }
    }

    private static ArchivoRecibido recibido(FilaDeArchivo fila) {
        return new ArchivoRecibido(
                fila.id(),
                Optional.ofNullable(fila.bancoId()),
                Optional.ofNullable(fila.bankPackId()),
                fila.tipo(),
                fila.origen(),
                Optional.ofNullable(fila.descargaRpaId()),
                fila.nombreOriginal(),
                fila.hashSha256(),
                fila.tamanoBytes(),
                Optional.ofNullable(fila.archivoPadreId()),
                fila.estado(),
                Optional.ofNullable(fila.errorDetalle()),
                Optional.ofNullable(fila.totalRegistros()),
                Optional.ofNullable(fila.totalMonto()).map(Money::exacto),
                fila.recibidoAt(),
                Optional.ofNullable(fila.procesadoAt()),
                fila.createdBy());
    }

    /** Una carga terminada del reporte de BC. */
    public record CargaDelReporte(long archivoId, OffsetDateTime procesadaAt) {}

    /**
     * Lo que declaran los archivos del banco, para la ecuación de control.
     *
     * @param total las filas de detalle y la suma de sus totales declarados, más los vales que el liquidador rechazó y
     *     que lista sin sumarlos en sus totales (AP-409): así se compara con todos los vales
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

    /** Un archivo rechazado que debía ser parte de una entrega o de un corte, con su motivo (AP-407). */
    public record ArchivoRechazado(long id, String nombre, String motivo) {}

    /**
     * Los archivos rechazados de una entrega en ZIP, aunque la entrega sea válida (AP-407). Cuenta también el repetido de
     * uno que ya estaba rechazado: tampoco entra.
     */
    @Transactional(readOnly = true)
    public List<ArchivoRechazado> rechazadosDeLaEntrega(long archivoId) {
        JsonNode miembros = archivos.findById(archivoId)
                .map(ArchivoIngestado::getMetadatos)
                .map(metadatos -> JSON.readTree(metadatos).path(MIEMBROS))
                .orElseGet(JSON::missingNode);
        List<Long> ids = new ArrayList<>();
        for (JsonNode miembro : miembros) {
            if (miembro.path(ARCHIVO_DEL_MIEMBRO).isNumber()) {
                ids.add(miembro.path(ARCHIVO_DEL_MIEMBRO).longValue());
            }
        }
        return ids.isEmpty()
                ? List.of()
                : archivos.findByIdInOrderById(ids).stream()
                        .filter(archivo -> EstadoArchivo.RECHAZADO.name().equals(archivo.getEstado()))
                        .map(IngestaQueryService::rechazado)
                        .toList();
    }

    /** Los archivos rechazados de las entregas de un corte: el corte está incompleto mientras haya alguno (AP-407). */
    @Transactional(readOnly = true)
    public List<ArchivoRechazado> rechazadosDelCorte(long bancoId, long corteId) {
        return archivos.rechazadosDelCorte(bancoId, corteId).stream()
                .map(IngestaQueryService::rechazado)
                .toList();
    }

    private static ArchivoRechazado rechazado(ArchivoIngestado archivo) {
        return new ArchivoRechazado(archivo.getId(), archivo.getNombreOriginal(), archivo.getErrorDetalle());
    }

    /**
     * Un insumo del corte que se validó con otro pack que el habilitado (HC-08; AP-282).
     *
     * @param normalizado si sus vales ya se normalizaron en una corrida que falló
     */
    public record InsumoConOtroPack(long archivoId, String nombre, Long bankPackId, boolean normalizado) {}

    /** Los insumos del corte que se validaron con otro pack que el que sellará la corrida. */
    @Transactional(readOnly = true)
    public List<InsumoConOtroPack> insumosConOtroPack(long bancoId, long corteId, long bankPackId) {
        return archivos.insumosDelCorte(bancoId, corteId).stream()
                .filter(archivo -> !Objects.equals(archivo.getBankPackId(), bankPackId))
                .map(archivo -> new InsumoConOtroPack(
                        archivo.getId(),
                        archivo.getNombreOriginal(),
                        archivo.getBankPackId(),
                        archivo.getTotalRegistros() != null))
                .toList();
    }

    /** Un insumo que se volvió a validar con el pack habilitado al lanzar su corrida (HC-08; AP-282). */
    public record InsumoRevalidado(String nombre, String packAnterior, String pack) {

        /** Lo que avisa el resultado de la corrida. */
        public String aviso() {
            return "El archivo «" + nombre + "» se volvió a validar con el pack " + pack + ": se había validado con el "
                    + packAnterior + ", que ya no está desplegado";
        }
    }

    /** Los insumos que se volvieron a validar al lanzar esa corrida; no los de otra, como un reproceso del corte. */
    @Transactional(readOnly = true)
    public List<InsumoRevalidado> revalidadosEn(long corridaId, List<Long> ids) {
        List<InsumoRevalidado> revalidados = new ArrayList<>();
        for (ArchivoIngestado archivo : archivos.findByIdInOrderById(ids)) {
            JsonNode revalidacion = archivo.getMetadatos() == null
                    ? JSON.missingNode()
                    : JSON.readTree(archivo.getMetadatos()).path(REVALIDACION);
            JsonNode corrida = revalidacion.path("corrida_id");
            if (corrida.isNumber() && corrida.longValue() == corridaId) {
                revalidados.add(new InsumoRevalidado(
                        archivo.getNombreOriginal(),
                        revalidacion.path("pack_anterior").stringValue(),
                        revalidacion.path("pack").stringValue()));
            }
        }
        return revalidados;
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
     * Las cuentas por cobrar de una carga, con las llaves que pide el liquidador (DEC-006). Las de identidad repetida
     * salen marcadas: el cruce las reporta como colisión y nunca las cruza solas (HU-021).
     *
     * @param llaves los campos canónicos de las llaves de todos los niveles del liquidador
     * @throws IllegalArgumentException si una llave no tiene con qué compararse en la cuenta por cobrar
     */
    @Transactional(readOnly = true)
    public List<PartidaCandidata> partidasDeLaCarga(long cargaId, List<String> llaves) {
        llaves.stream()
                .filter(llave -> !PartidaAbiertaErpRepository.LLAVES.containsKey(llave))
                .findFirst()
                .ifPresent(llave -> {
                    throw new IllegalArgumentException(
                            "La llave " + llave + " no es una columna de la cuenta por cobrar");
                });
        return partidas.deLaCarga(cargaId).stream()
                .map(partida -> {
                    Map<String, String> delLiquidador = new HashMap<>();
                    llaves.forEach(
                            llave -> delLiquidador.put(llave, partida.llaves().get(llave)));
                    return new PartidaCandidata(
                            partida.id(),
                            partida.identidadHash(),
                            delLiquidador,
                            Money.exacto(partida.valor()),
                            partida.identidadUnica());
                })
                .toList();
    }

    /**
     * Lo que el archivo al ERP necesita de una cuenta por cobrar: sus llaves como están en BC, su asiento y su cuenta. Su
     * fecha es solo para el Excel de lo conciliado (AP-402).
     */
    public record PartidaParaExportar(String lote, String voucher, String asiento, String cuenta, LocalDate fecha) {}

    /** Lo que el archivo al ERP necesita de unas cuentas por cobrar, por su id. */
    @Transactional(readOnly = true)
    public Map<Long, PartidaParaExportar> partidasParaExportar(List<Long> ids) {
        Map<Long, PartidaParaExportar> porId = new LinkedHashMap<>();
        partidas.paraExportar(ids)
                .forEach(partida -> porId.put(
                        partida.id(),
                        new PartidaParaExportar(
                                partida.lote(),
                                partida.voucher(),
                                partida.asiento(),
                                partida.cuenta(),
                                partida.fecha())));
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

    /**
     * Una línea de AX de una partida en varias líneas (AP-364).
     *
     * @param identidadUnica si su identidad no se repite en su carga
     * @param vigente si es del reporte cargado actualmente
     */
    public record LineaDeCobro(long id, String identidadHash, Money valor, boolean identidadUnica, boolean vigente) {}

    /** Las líneas de AX de unas cuentas por cobrar, en orden de id; las que no existen no están. */
    @Transactional(readOnly = true)
    public List<LineaDeCobro> lineasDeCobro(List<Long> ids) {
        return partidas.lineasDeCobro(ids).stream()
                .map(fila -> new LineaDeCobro(
                        fila.id(),
                        fila.identidadHash(),
                        Money.exacto(fila.valor()),
                        fila.identidadUnica(),
                        fila.vigente()))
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
                JsonNode rechazados = declarado.path(RECHAZADOS).path(IMPORTE_DECLARADO);
                if (rechazados.isString()) {
                    total = total.mas(new Recuento(0, Money.de(rechazados.stringValue())));
                }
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

    /** Un movimiento del estado de cuenta del banco receptor (AP-226). */
    public record MovimientoBancario(
            long id,
            LocalDate fecha,
            String tipo,
            Money valor,
            String concepto,
            String documento,
            String liquidacion5d,
            String estadoConciliacion) {}

    /** Los créditos de los estados de cuenta cargados entre dos fechas, en orden de fecha. */
    @Transactional(readOnly = true)
    public List<MovimientoBancario> creditosEntre(LocalDate desde, LocalDate hasta) {
        return movimientosBancarios.creditos(desde, hasta).stream()
                .map(IngestaQueryService::movimiento)
                .toList();
    }

    /**
     * Todos los movimientos de los estados de cuenta cargados, créditos y débitos, en orden de fecha: los del liquidador,
     * porque el layout excluye al cargar los que no son suyos (PM-01). Para el libro de cuadre (AP-291).
     */
    @Transactional(readOnly = true)
    public List<MovimientoBancario> movimientosDelEstadoDeCuenta() {
        return movimientosBancarios.todos().stream()
                .map(IngestaQueryService::movimiento)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<MovimientoBancario> movimientosBancarios(Collection<Long> ids) {
        return movimientosBancarios.porIds(ids).stream()
                .map(IngestaQueryService::movimiento)
                .toList();
    }

    /** Si ya se cargó algún estado de cuenta: sin él no hay con qué cruzar las liquidaciones. */
    @Transactional(readOnly = true)
    public boolean hayEstadoDeCuenta() {
        return movimientosBancarios.hayMovimientos();
    }

    private static MovimientoBancario movimiento(PartidaEstadoCuentaRepository.MovimientoFila fila) {
        return new MovimientoBancario(
                fila.id(),
                fila.fecha(),
                fila.tipo(),
                Money.exacto(fila.valor()),
                fila.concepto(),
                fila.referenciaBancaria(),
                fila.liquidacion5d(),
                fila.estadoConciliacion());
    }
}
