package com.veris.conciliacion.batch.aplicacion.ingesta;

import com.veris.conciliacion.batch.aplicacion.auditoria.AuditoriaService;
import com.veris.conciliacion.batch.aplicacion.catalogos.CatalogoQueryService;
import com.veris.conciliacion.batch.aplicacion.comun.RestriccionDelModelo;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService;
import com.veris.conciliacion.batch.aplicacion.corte.CorteService;
import com.veris.conciliacion.batch.aplicacion.corte.CorteService.Asignacion;
import com.veris.conciliacion.batch.aplicacion.corte.CorteService.CorteNoAmpliable;
import com.veris.conciliacion.batch.aplicacion.parametros.BankPackQueryService;
import com.veris.conciliacion.batch.aplicacion.parametros.PackDesplegado;
import com.veris.conciliacion.batch.configuracion.PropiedadesEntrada;
import com.veris.conciliacion.batch.persistencia.compartido.ParticionesMensuales;
import com.veris.conciliacion.batch.persistencia.compartido.ReintentoAnteInterbloqueo;
import com.veris.conciliacion.batch.persistencia.ingesta.ArchivoIngestado;
import com.veris.conciliacion.batch.persistencia.ingesta.ArchivoIngestado.Copia;
import com.veris.conciliacion.batch.persistencia.ingesta.ArchivoIngestado.Procedencia;
import com.veris.conciliacion.batch.persistencia.ingesta.ArchivoIngestadoRepository;
import com.veris.conciliacion.batch.persistencia.ingesta.PartidaAbiertaErpRepository;
import com.veris.conciliacion.batch.persistencia.ingesta.PartidaAbiertaErpRepository.PartidaNueva;
import com.veris.conciliacion.batch.persistencia.ingesta.PartidaAbiertaErpRepository.ResumenDeCarga;
import com.veris.conciliacion.batch.persistencia.ingesta.PartidaEstadoCuentaRepository;
import com.veris.conciliacion.batch.persistencia.ingesta.PartidaEstadoCuentaRepository.MovimientoNuevo;
import com.veris.conciliacion.core.calendar.SemanaDeCorte;
import com.veris.conciliacion.core.canonical.IdentidadDePartida;
import com.veris.conciliacion.core.canonical.Money;
import com.veris.conciliacion.core.pack.LayoutDelPack;
import com.veris.conciliacion.core.pack.RolLayout;
import com.veris.conciliacion.core.parsing.LecturaNoValida;
import com.veris.conciliacion.core.parsing.ResultadoNormalizacion;
import com.veris.conciliacion.core.puertos.AlmacenArchivos;
import com.veris.conciliacion.core.puertos.AlmacenArchivos.AlmacenNoDisponible;
import com.veris.conciliacion.core.puertos.AlmacenArchivos.ArchivoAlmacenado;
import com.veris.conciliacion.core.puertos.AlmacenArchivos.ArchivoDemasiadoGrande;
import com.veris.conciliacion.core.puertos.Reloj;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * La ingesta de archivos (CMP-ING; BACKEND_COMPONENT_DESIGN §3.1): recibir (TRX-01) y validar (TRX-02), en dos
 * transacciones, y cargar el reporte de BC (TRX-12). Todo archivo es no confiable (DEC-014): su copia se guarda antes
 * de nada, su formato se comprueba por el contenido y su nombre es solo un dato.
 */
@Service
public class IngestaService {

    /**
     * Cómo empieza el motivo de un archivo que el pack deshabilita (AP-253): no es un error del liquidador, y el reporte
     * para el banco no lo incluye (AP-276).
     */
    public static final String MOTIVO_DESHABILITADO = "Archivo deshabilitado en el pack";

    private static final Logger LOG = LoggerFactory.getLogger(IngestaService.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String TABLA = "archivos_ingestados";

    private static final String SIN_NOMBRE = "sin-nombre";
    /** El proceso de carga del archivo, en sus metadatos (AP-369). */
    private static final String PROCESO = "proceso";
    /** Los cortes que absorbió el de la liquidación, en la auditoría de su validación (AP-369). */
    private static final String CORTES_ABSORBIDOS = "cortes_absorbidos";

    private static final int LARGO_MAXIMO_NOMBRE = 255;
    /** El campo canónico de la fecha del vale: el corte es la semana de la más reciente (AP-188). */
    private static final String FECHA_DEL_VALE = "fecha_vale";

    private static final String NORMALIZACION = "normalizacion";
    private static final String CARGA = "carga";
    /** Partidas del reporte de BC por transacción: provisional hasta medirlo (TSK-020; BDT-19; AP-190). */
    private static final int PARTIDAS_POR_BLOQUE = 1_000;

    private final AlmacenArchivos almacen;
    private final ArchivoIngestadoRepository archivos;
    private final CatalogoQueryService catalogos;
    private final BankPackQueryService packs;
    private final AuditoriaService auditoria;
    private final PropiedadesEntrada limites;
    private final LecturaDeExcel lectura;
    private final CorteService cortes;
    private final PartidaAbiertaErpRepository partidasErp;
    private final PartidaEstadoCuentaRepository movimientos;
    private final ParticionesMensuales particiones;
    private final ReintentoAnteInterbloqueo reintento;
    private final Reloj reloj;
    private final CorridaQueryService corridas;
    private final TransactionTemplate transaccion;
    /** Una carga del reporte a la vez (TRX-12): basta en memoria porque hay una sola instancia (DEC-024). */
    private final ReentrantLock cargaDelReporte = new ReentrantLock();

    private static final String CREDITO = "CREDITO";
    private static final String DEBITO = "DEBITO";

    /** Otra carga del reporte de BC está en curso: esta no empieza (TRX-12). */
    public static final class CargaEnCurso extends RuntimeException {
        private static final long serialVersionUID = 1L;

        CargaEnCurso() {
            super("Hay otra carga del reporte de BC en curso: espere a que termine y vuelva a intentarlo");
        }
    }

    public IngestaService(
            AlmacenArchivos almacen,
            ArchivoIngestadoRepository archivos,
            CatalogoQueryService catalogos,
            BankPackQueryService packs,
            AuditoriaService auditoria,
            PropiedadesEntrada limites,
            LecturaDeExcel lectura,
            CorteService cortes,
            PartidaAbiertaErpRepository partidasErp,
            PartidaEstadoCuentaRepository movimientos,
            ParticionesMensuales particiones,
            ReintentoAnteInterbloqueo reintento,
            Reloj reloj,
            PlatformTransactionManager transacciones,
            CorridaQueryService corridas) {
        this.almacen = almacen;
        this.archivos = archivos;
        this.catalogos = catalogos;
        this.packs = packs;
        this.auditoria = auditoria;
        this.limites = limites;
        this.lectura = lectura;
        this.cortes = cortes;
        this.partidasErp = partidasErp;
        this.movimientos = movimientos;
        this.particiones = particiones;
        this.reintento = reintento;
        this.reloj = reloj;
        this.corridas = corridas;
        this.transaccion = new TransactionTemplate(transacciones);
    }

    /**
     * TRX-01: guarda una copia idéntica (CA-002-01) y registra el archivo como {@code RECIBIDO}. Un archivo idéntico a
     * uno anterior no se registra otra vez (CA-002-03), y uno que supera el tamaño máximo no se guarda (SEC-050).
     *
     * <p>Si llega dos veces a la vez, las dos peticiones pueden no ver el original y la segunda choca con la huella única
     * al registrarse (HV-10): entonces se busca el original en una transacción nueva, porque la que chocó quedó
     * abortada, y el resultado es el mismo que si hubieran llegado una detrás de otra.
     */
    @Transactional(propagation = Propagation.NEVER)
    public ResultadoRecepcion recibir(EntradaArchivo entrada) {
        AtomicReference<String> huella = new AtomicReference<>();
        try {
            return Objects.requireNonNull(transaccion.execute(estado -> recibir(entrada, huella)));
        } catch (DataIntegrityViolationException e) {
            if (huella.get() == null || !chocaConLaHuella(e)) {
                throw e;
            }
            return Objects.requireNonNull(transaccion.execute(
                    estado -> duplicado(entrada, huella.get()).orElseThrow(() -> e)));
        }
    }

    /** Por el nombre de la restricción, nunca por el texto del mensaje (ERROR_HANDLING_DESIGN §4). */
    private static boolean chocaConLaHuella(DataIntegrityViolationException error) {
        return RestriccionDelModelo.de(error)
                .filter(RestriccionDelModelo.ARCHIVO_REPETIDO::equals)
                .isPresent();
    }

    private ResultadoRecepcion recibir(EntradaArchivo entrada, AtomicReference<String> huella) {
        String nombre = nombreComoDato(entrada.nombre());
        Optional<Long> bancoId = entrada.tipo().llevaBanco()
                ? Optional.ofNullable(entrada.bancoCodigo()).flatMap(catalogos::idDeBanco)
                : Optional.empty();
        if (entrada.tipo().llevaBanco() && bancoId.isEmpty()) {
            return new ResultadoRecepcion.NoRecibido("El banco del archivo no está en el catálogo");
        }
        ArchivoAlmacenado almacenado;
        try {
            almacenado = almacen.guardar(entrada.contenido(), limites.tamano());
        } catch (ArchivoDemasiadoGrande e) {
            auditoria.registrar(
                    entrada.usuarioId(),
                    "ARCHIVO_DEMASIADO_GRANDE",
                    TABLA,
                    null,
                    Map.of(
                            "nombre", nombre,
                            "origen", entrada.origen().name(),
                            "limite_bytes", Long.toString(e.limiteBytes())));
            LOG.info(
                    "Archivo no recibido (RLG-06): tipo {}, origen {}, supera el límite de {} bytes",
                    entrada.tipo(),
                    entrada.origen(),
                    e.limiteBytes());
            return new ResultadoRecepcion.DemasiadoGrande(e.limiteBytes());
        } catch (AlmacenNoDisponible e) {
            LOG.error(
                    "ALERTA: no se pudo guardar la copia de un archivo {}; no se procesa (CA-002-04)",
                    entrada.origen(),
                    e);
            return new ResultadoRecepcion.NoGuardado(e.getMessage());
        }
        Optional<ResultadoRecepcion> duplicado = duplicado(entrada, almacenado.huella());
        if (duplicado.isPresent()) {
            return duplicado.get();
        }
        huella.set(almacenado.huella());
        ArchivoIngestado archivo = registrar(
                new Copia(nombre, almacenado.ruta(), almacenado.huella(), almacenado.tamanoBytes(), null),
                new Procedencia(
                        bancoId.orElse(null),
                        entrada.tipo().name(),
                        entrada.origen().name(),
                        entrada.usuarioId()),
                Map.of());
        entrada.proceso()
                .ifPresent(proceso -> archivo.anotarMetadatos(
                        JSON.createObjectNode().put(PROCESO, proceso.toString()).toString()));
        return new ResultadoRecepcion.Recibido(archivo.getId());
    }

    /** El archivo vivo con la misma huella, si lo hay: se audita el intento y no se registra otra vez (CA-002-03). */
    private Optional<ResultadoRecepcion> duplicado(EntradaArchivo entrada, String huella) {
        return archivos.noAnuladoConHuella(huella).map(original -> {
            auditoria.registrar(
                    entrada.usuarioId(),
                    "ARCHIVO_DUPLICADO",
                    TABLA,
                    original.getId(),
                    Map.of(
                            "nombre",
                            nombreComoDato(entrada.nombre()),
                            "origen",
                            entrada.origen().name()));
            LOG.info(
                    "Archivo repetido (RLG-06): origen {}, huella {}, igual al archivo {}",
                    entrada.origen(),
                    huella,
                    original.getId());
            return new ResultadoRecepcion.Duplicado(original.getId(), original.getRecibidoAt());
        });
    }

    /**
     * TRX-02: valida un archivo recibido. Su formato se comprueba por el contenido (SEC-053) y su banco tiene que tener
     * un pack habilitado. Un ZIP se expande: cada Excel de liquidación que trae queda como archivo hijo, validado a su
     * vez (CA-015-02); las copias en texto se anotan sin leerlas (AP-188).
     *
     * @throws com.veris.conciliacion.core.comun.TransicionInvalida si el archivo ya no está {@code RECIBIDO}
     */
    @Transactional
    public EstadoArchivo validar(long archivoId) {
        ArchivoIngestado archivo = archivos.findById(archivoId)
                .orElseThrow(() -> new IllegalArgumentException("No existe el archivo " + archivoId));
        EstadoArchivo.valueOf(archivo.getEstado()).pasarA(EstadoArchivo.VALIDADO);
        Optional<PackDesplegado> pack = packDe(archivo);
        if (pack.isEmpty()) {
            return rechazar(archivo, "El banco del archivo no tiene un pack habilitado: revise el despliegue de packs");
        }
        return switch (formatoDe(archivo.getRutaAlmacen())) {
            case EXCEL_97 -> validarExcel(archivo, pack.get());
            // Un .xlsx es un ZIP: el reporte del ERP y el estado de cuenta se leen como libro y el lector rechaza un
            // ZIP
            // que no lo sea
            case ZIP ->
                TipoInsumo.valueOf(archivo.getTipo()).usaPackComun()
                        ? validarExcel(archivo, pack.get())
                        : expandir(archivo, pack.get());
            case OTRO ->
                rechazar(archivo, "El contenido no es un Excel ni un ZIP, diga lo que diga su nombre (SEC-053)");
        };
    }

    private EstadoArchivo expandir(ArchivoIngestado zip, PackDesplegado pack) {
        if (TipoInsumo.valueOf(zip.getTipo()) != TipoInsumo.LIQUIDACION) {
            return rechazar(zip, "Solo una liquidación puede llegar en un ZIP");
        }
        ExpansionZip.Contenido expandido;
        try (InputStream contenido = almacen.abrir(zip.getRutaAlmacen())) {
            expandido = ExpansionZip.expandir(contenido, zip.getTamanoBytes(), limites, criterio(pack), almacen);
        } catch (ExpansionZip.ZipNoValido e) {
            return rechazar(zip, e.getMessage());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        ObjectNode metadatos = JSON.createObjectNode();
        proceso(zip).ifPresent(proceso -> metadatos.put(PROCESO, proceso));
        expandido.carpeta().ifPresent(carpeta -> metadatos.put("carpeta", nombreComoDato(carpeta)));
        ArrayNode detalle = metadatos.putArray(IngestaQueryService.MIEMBROS);
        int utiles = 0;
        for (ExpansionZip.Miembro miembro : expandido.miembros()) {
            ObjectNode fila =
                    detalle.addObject().put("nombre", miembro.nombre()).put("tamano_bytes", miembro.tamanoBytes());
            if (miembro.clase() == ExpansionZip.Clase.LIQUIDACION) {
                utiles += registrarMiembro(zip, pack, miembro, fila) ? 1 : 0;
            } else {
                fila.put("estado", miembro.clase().name());
                motivoDeshabilitado(pack, miembro.nombre()).ifPresent(motivo -> fila.put("motivo", motivo));
            }
        }
        zip.anotarMetadatos(metadatos.toString());
        if (utiles == 0) {
            return rechazar(zip, "El ZIP no trae ningún Excel de liquidación válido que no se hubiera recibido ya");
        }
        return aceptar(zip, pack);
    }

    /** Un Excel de liquidación del ZIP: repetido, o archivo hijo validado o rechazado. Dice si sirve. */
    private boolean registrarMiembro(
            ArchivoIngestado zip, PackDesplegado pack, ExpansionZip.Miembro miembro, ObjectNode fila) {
        ArchivoAlmacenado copia = miembro.almacenado();
        Optional<ArchivoIngestado> repetido = archivos.noAnuladoConHuella(copia.huella());
        if (repetido.isPresent()) {
            auditoria.registrar(
                    zip.getCreatedBy(),
                    "ARCHIVO_DUPLICADO",
                    TABLA,
                    repetido.get().getId(),
                    Map.of("nombre", miembro.nombre(), "zip_id", Long.toString(zip.getId())));
            LOG.info(
                    "Archivo repetido en el ZIP {} (RLG-06): huella {}, igual al archivo {}",
                    zip.getId(),
                    copia.huella(),
                    repetido.get().getId());
            fila.put("estado", "REPETIDO")
                    .put(IngestaQueryService.ARCHIVO_DEL_MIEMBRO, repetido.get().getId());
            return false;
        }
        ArchivoIngestado hijo = registrar(
                new Copia(miembro.nombre(), copia.ruta(), copia.huella(), copia.tamanoBytes(), zip.getId()),
                zip.procedencia(),
                Map.of("zip_id", Long.toString(zip.getId())));
        EstadoArchivo estado = formatoDe(hijo.getRutaAlmacen()) == FormatoArchivo.EXCEL_97
                ? validarExcel(hijo, pack)
                : rechazar(hijo, "El contenido no es un Excel 97-2003, diga lo que diga su nombre (SEC-053)");
        fila.put("estado", estado.name()).put(IngestaQueryService.ARCHIVO_DEL_MIEMBRO, hijo.getId());
        return estado == EstadoArchivo.VALIDADO;
    }

    private ArchivoIngestado registrar(Copia copia, Procedencia procedencia, Map<String, String> contexto) {
        ArchivoIngestado archivo =
                archivos.save(new ArchivoIngestado(copia, procedencia, EstadoArchivo.RECIBIDO.name()));
        Map<String, String> completo = new LinkedHashMap<>(contexto);
        completo.put("origen", procedencia.origen());
        auditar(archivo, "ARCHIVO_INGESTADO", completo);
        LOG.info(
                "Archivo {} recibido (RLG-06): tipo {}, origen {}, {} bytes, huella {}{}",
                archivo.getId(),
                archivo.getTipo(),
                archivo.getOrigen(),
                archivo.getTamanoBytes(),
                archivo.getHashSha256(),
                archivo.getArchivoPadreId() == null ? "" : ", del archivo " + archivo.getArchivoPadreId());
        return archivo;
    }

    /** Un Excel: la liquidación y el reporte de BC se leen con su layout; los demás insumos, todavía no. */
    private EstadoArchivo validarExcel(ArchivoIngestado archivo, PackDesplegado pack) {
        return switch (TipoInsumo.valueOf(archivo.getTipo())) {
            case LIQUIDACION -> validarLiquidacion(archivo, pack);
            case PARTIDAS_ABIERTAS_ERP -> validarReporteErp(archivo, pack);
            case ESTADO_CUENTA -> validarEstadoCuenta(archivo, pack);
            default -> aceptar(archivo, pack, Map.of());
        };
    }

    /**
     * Una liquidación se lee con el layout de su pack. Se rechaza si no se puede leer con él (CA-015-03) o si un bloque
     * no cuadra (AP-188 b) o tiene un vale que no se puede leer (AP-541); si no, se le asegura el corte de la semana de su vale más reciente (AP-188).
     */
    private EstadoArchivo validarLiquidacion(ArchivoIngestado archivo, PackDesplegado pack) {
        return switch (leerLiquidacion(archivo, pack)) {
            case LecturaRechazada noValida -> rechazar(archivo, pack, noValida, "vouchers");
            case LiquidacionLeida leida -> {
                Asignacion asignacion;
                try {
                    asignacion = anotarLectura(archivo, leida);
                } catch (CorteNoAmpliable e) {
                    yield rechazar(archivo, e.getMessage());
                }
                Map<String, String> contexto = new LinkedHashMap<>();
                contexto.put(IngestaQueryService.CORTE, Long.toString(asignacion.corteId()));
                if (!asignacion.absorbidos().isEmpty()) {
                    contexto.put(CORTES_ABSORBIDOS, asignacion.absorbidos().toString());
                }
                yield aceptar(archivo, pack, contexto);
            }
        };
    }

    /**
     * Vuelve a validar con el pack habilitado una liquidación que se validó con otro y que todavía no se normalizó, al
     * lanzar la corrida de su corte (HC-08; AP-282). Es la misma comprobación que al recibirla, sobre la copia
     * guardada: lo recibido no cambia (AP-262). Si pasa, queda sellada con el pack habilitado, con su corte y sus filas
     * apartadas u observadas de nuevo, y conserva su estado. Si no pasa, no cambia nada.
     *
     * @param usuarioId quien lanza la corrida
     * @return por qué ya no pasa; vacío si pasó
     * @throws IllegalStateException si no es una liquidación validada sin normalizar
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<String> revalidar(long archivoId, PackDesplegado pack, long usuarioId) {
        ArchivoIngestado archivo = archivos.findById(archivoId)
                .orElseThrow(() -> new IllegalArgumentException("No existe el archivo " + archivoId));
        EstadoArchivo estado = EstadoArchivo.valueOf(archivo.getEstado());
        boolean pendiente = TipoInsumo.LIQUIDACION.name().equals(archivo.getTipo())
                && (estado == EstadoArchivo.VALIDADO || estado == EstadoArchivo.ERROR_PROCESO)
                && archivo.getTotalRegistros() == null;
        if (!pendiente) {
            throw new IllegalStateException("El archivo " + archivoId
                    + " no es una liquidación validada sin normalizar: no se vuelve a validar");
        }
        Long anterior = archivo.getBankPackId();
        return switch (leerLiquidacion(archivo, pack)) {
            case LecturaRechazada noValida -> Optional.of(noValida.motivo());
            case LiquidacionLeida leida -> {
                Asignacion asignacion;
                try {
                    asignacion = anotarLectura(archivo, leida);
                } catch (CorteNoAmpliable e) {
                    yield Optional.of(e.getMessage());
                }
                long corteId = asignacion.corteId();
                ObjectNode metadatos = (ObjectNode) JSON.readTree(archivo.getMetadatos());
                metadatos
                        .putObject(IngestaQueryService.REVALIDACION)
                        .put("pack_anterior", packs.versionDe(anterior))
                        .put("pack", pack.pack().ref().packVersion());
                archivo.anotarMetadatos(metadatos.toString());
                archivo.sellarConPack(pack.bankPackId());
                Map<String, String> contexto = new LinkedHashMap<>();
                contexto.put(IngestaQueryService.CORTE, Long.toString(corteId));
                contexto.put("bank_pack_id", Long.toString(pack.bankPackId()));
                contexto.put("pack_anterior", String.valueOf(anterior));
                contexto.put("tipo", archivo.getTipo());
                if (!asignacion.absorbidos().isEmpty()) {
                    contexto.put(CORTES_ABSORBIDOS, asignacion.absorbidos().toString());
                }
                auditoria.registrar(usuarioId, "ARCHIVO_VALIDADO", TABLA, archivo.getId(), contexto);
                yield Optional.empty();
            }
        };
    }

    /**
     * Anota en cada liquidación que se volvió a validar la corrida que la usa, para que esa corrida lo avise en su
     * resultado y un reproceso del corte no lo repita (AP-282).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void anotarRevalidacion(long corridaId, List<Long> archivoIds) {
        for (ArchivoIngestado archivo : archivos.findByIdInOrderById(archivoIds)) {
            ObjectNode metadatos = (ObjectNode) JSON.readTree(archivo.getMetadatos());
            if (metadatos.get(IngestaQueryService.REVALIDACION) instanceof ObjectNode revalidacion) {
                revalidacion.put("corrida_id", corridaId);
                archivo.anotarMetadatos(metadatos.toString());
            }
        }
    }

    /** Lo que dejó leer una liquidación con el layout de un pack: lista para aceptar, o el motivo para no hacerlo. */
    private sealed interface LecturaDeLiquidacion permits LiquidacionLeida, LecturaRechazada {}

    private record LiquidacionLeida(ResultadoNormalizacion resultado, SemanaDeCorte semana)
            implements LecturaDeLiquidacion {}

    /**
     * @param resultado lo que se pudo leer, para guardar sus filas observadas; vacío si no se llegó a leer
     * @param filas las filas que señala el lector, si no se llegó a leer (AP-541)
     */
    private record LecturaRechazada(
            String motivo, Optional<ResultadoNormalizacion> resultado, List<ResultadoNormalizacion.Anotacion> filas)
            implements LecturaDeLiquidacion {

        LecturaRechazada(String motivo) {
            this(motivo, Optional.empty(), List.of());
        }

        LecturaRechazada(String motivo, ResultadoNormalizacion resultado) {
            this(motivo, Optional.of(resultado), List.of());
        }

        LecturaRechazada(LecturaNoValida causa) {
            this(causa.getMessage(), Optional.empty(), causa.filas());
        }
    }

    private LecturaDeLiquidacion leerLiquidacion(ArchivoIngestado archivo, PackDesplegado pack) {
        Optional<String> deshabilitado = motivoDeshabilitado(pack, archivo.getNombreOriginal());
        if (deshabilitado.isPresent()) {
            return new LecturaRechazada(MOTIVO_DESHABILITADO + " (AP-253): " + deshabilitado.get());
        }
        ResultadoNormalizacion resultado;
        try {
            resultado = lectura.liquidacion(archivo.getRutaAlmacen(), archivo.getNombreOriginal(), pack);
        } catch (LecturaNoValida e) {
            return new LecturaRechazada(e);
        }
        if (!resultado.cuadra()) {
            return new LecturaRechazada(
                    "El total de un bloque no cuadra con su detalle (AP-188 b): "
                            + String.join(". ", resultado.descuadres()),
                    resultado);
        }
        if (!resultado.observadas().isEmpty()) {
            return new LecturaRechazada(valesSinLeer(resultado.observadas()), resultado);
        }
        Optional<LocalDate> fecha = resultado.fechaMasReciente(FECHA_DEL_VALE);
        if (fecha.isEmpty()) {
            return new LecturaRechazada(
                    "El archivo no trae ningún vale con una fecha que se pueda normalizar", resultado);
        }
        Optional<DayOfWeek> dia = pack.pack().diaDeCorte();
        if (dia.isEmpty()) {
            return new LecturaRechazada("El pack del banco no declara su día de corte (calendario.corte.dia)");
        }
        return new LiquidacionLeida(resultado, SemanaDeCorte.que(fecha.get(), dia.get()));
    }

    /**
     * Una liquidación con un vale que no se puede leer se rechaza entera (AP-541): el vale no llegaría a la bandeja y la
     * ecuación de control de su corrida no cuadraría, así que el corte se quedaría sin archivo para el ERP (CA-024-02).
     */
    private static String valesSinLeer(List<ResultadoNormalizacion.Anotacion> observadas) {
        ResultadoNormalizacion.Anotacion primera = observadas.getFirst();
        String cuantos = observadas.size() == 1
                ? "Hay un vale que no se puede leer, en la fila "
                : "Hay " + observadas.size() + " vales que no se pueden leer. El primero, en la fila ";
        return cuantos + primera.linea() + ": " + primera.motivo();
    }

    /**
     * Le asigna a la liquidación su corte y deja en {@code metadatos} sus filas apartadas u observadas, con línea y motivo
     * y sin su contenido (BDD-39; AP-189). El corte es el de la semana de su vale más reciente (AP-188) o, si llegó en un
     * proceso de carga, el del proceso, ampliado para cubrir su semana (AP-369): las liquidaciones de los cortes que
     * absorba pasan a él.
     *
     * @return el corte y los que absorbió
     * @throws CorteNoAmpliable si el proceso tendría que mezclarse con un corte con corridas o no abierto (D3)
     */
    private Asignacion anotarLectura(ArchivoIngestado archivo, LiquidacionLeida leida) {
        ResultadoNormalizacion resultado = leida.resultado();
        Optional<String> proceso = proceso(archivo);
        Asignacion asignacion = cortes.asignar(
                archivo.getBancoId(),
                leida.semana(),
                proceso.isPresent(),
                proceso.flatMap(uno -> archivos.corteDelProceso(archivo.getBancoId(), uno)));
        if (!asignacion.absorbidos().isEmpty()) {
            archivos.moverDeCorte(asignacion.absorbidos(), asignacion.corteId());
        }
        long corteId = asignacion.corteId();
        ObjectNode metadatos = metadatosDeLectura(resultado, corteId, leida.semana());
        proceso.ifPresent(uno -> metadatos.put(PROCESO, uno));
        archivo.anotarMetadatos(metadatos.toString());
        if (!resultado.apartados().isEmpty()
                || !resultado.observadas().isEmpty()
                || !resultado.avisos().isEmpty()) {
            LOG.warn(
                    "El archivo {} tiene {} filas apartadas, {} observadas y {} avisos: constan en sus metadatos",
                    archivo.getId(),
                    resultado.apartados().size(),
                    resultado.observadas().size(),
                    resultado.avisos().size());
        }
        return asignacion;
    }

    /** El proceso de carga del archivo o, si salió de un ZIP, el del ZIP (AP-369). */
    private Optional<String> proceso(ArchivoIngestado archivo) {
        Optional<String> propio = procesoAnotado(archivo.getMetadatos());
        if (propio.isPresent() || archivo.getArchivoPadreId() == null) {
            return propio;
        }
        return archivos.findById(archivo.getArchivoPadreId()).flatMap(zip -> procesoAnotado(zip.getMetadatos()));
    }

    private static Optional<String> procesoAnotado(String metadatos) {
        if (metadatos == null) {
            return Optional.empty();
        }
        JsonNode proceso = JSON.readTree(metadatos).path(PROCESO);
        return proceso.isString() ? Optional.of(proceso.stringValue()) : Optional.empty();
    }

    private static ObjectNode metadatosDeLectura(ResultadoNormalizacion resultado, long corteId, SemanaDeCorte semana) {
        ObjectNode metadatos = JSON.createObjectNode();
        metadatos.put(IngestaQueryService.CORTE, corteId);
        metadatos
                .putObject("corte")
                .put("desde", semana.desde().toString())
                .put("hasta", semana.hasta().toString());
        anotarRegistros(metadatos, resultado, "vouchers");
        return metadatos;
    }

    /**
     * Cuántos registros se leyeron y qué fue de ellos: los útiles (vouchers o partidas), los excluidos por filtro, y los
     * apartados y observados con línea y motivo, sin su contenido (BDD-39). Los avisos van aparte, porque su fila ya
     * acabó en otro sitio (AP-285).
     */
    private static void anotarRegistros(ObjectNode metadatos, ResultadoNormalizacion resultado, String utiles) {
        ObjectNode registros = metadatos.putObject(IngestaQueryService.REGISTROS);
        registros.put("leidos", resultado.registrosLeidos());
        registros.put(utiles, resultado.vouchers().size());
        ObjectNode excluidos = registros.putObject("excluidos");
        resultado.excluidos().forEach(excluidos::put);
        ArrayNode apartados = registros.putArray("apartados");
        resultado
                .apartados()
                .forEach(a -> apartados.addObject().put("linea", a.linea()).put("motivo", a.motivo()));
        ArrayNode observadas = registros.putArray("observadas");
        resultado
                .observadas()
                .forEach(o -> observadas.addObject().put("linea", o.linea()).put("motivo", o.motivo()));
        if (!resultado.porRevisar().isEmpty()) {
            ArrayNode porRevisar = registros.putArray(FilasObservadasQueryService.POR_REVISAR);
            resultado
                    .porRevisar()
                    .forEach(r -> porRevisar.addObject().put("linea", r.linea()).put("motivo", r.motivo()));
        }
        if (!resultado.avisos().isEmpty()) {
            ArrayNode avisos = registros.putArray(FilasObservadasQueryService.AVISOS);
            resultado
                    .avisos()
                    .forEach(a -> avisos.addObject().put("linea", a.linea()).put("motivo", a.motivo()));
        }
        resultado.declarado().ifPresent(declarado -> {
            ObjectNode nodo = registros.putObject(IngestaQueryService.DECLARADO);
            nodo.put("registros", declarado.registrosDeDetalle());
            ObjectNode importes = nodo.putObject("importes");
            declarado.importes().forEach((campo, importe) -> importes.put(campo, importe.toString()));
            if (!declarado.rechazados().isEmpty()) {
                ObjectNode rechazados = nodo.putObject(IngestaQueryService.RECHAZADOS);
                declarado.rechazados().forEach((campo, importe) -> rechazados.put(campo, importe.toString()));
            }
        });
    }

    /**
     * Los insumos de una corrida pasan a {@code PROCESANDO} (paso {@code PREPARAR}; MODULE_RESPONSIBILITIES §5). Uno que
     * ya lo está no cambia: el paso se puede repetir.
     */
    @Transactional
    public void marcarProcesando(List<Long> ids) {
        for (ArchivoIngestado archivo : archivos.findByIdInOrderById(ids)) {
            EstadoArchivo estado = EstadoArchivo.valueOf(archivo.getEstado());
            if (estado != EstadoArchivo.PROCESANDO) {
                archivo.cambiarEstado(estado.pasarA(EstadoArchivo.PROCESANDO).name());
            }
        }
    }

    /**
     * Los insumos de una corrida que falló quedan {@code ERROR_PROCESO} (EST-01): una corrida nueva del corte los
     * retoma. Los que no llegaron a {@code PROCESANDO} no cambian.
     */
    @Transactional
    public void marcarErrorProceso(List<Long> ids) {
        for (ArchivoIngestado archivo : archivos.findByIdInOrderById(ids)) {
            if (EstadoArchivo.valueOf(archivo.getEstado()) == EstadoArchivo.PROCESANDO) {
                archivo.cambiarEstado(EstadoArchivo.ERROR_PROCESO.name());
            }
        }
    }

    /** Los insumos de una corrida completada quedan {@code PROCESADO} (paso {@code CONTROLAR}). */
    @Transactional
    public void marcarProcesados(List<Long> ids) {
        for (ArchivoIngestado archivo : archivos.findByIdInOrderById(ids)) {
            EstadoArchivo estado = EstadoArchivo.valueOf(archivo.getEstado());
            if (estado != EstadoArchivo.PROCESADO) {
                archivo.cambiarEstado(estado.pasarA(EstadoArchivo.PROCESADO).name());
                archivo.anotarProcesado(reloj.ahora().atOffset(ZoneOffset.UTC));
            }
        }
    }

    /**
     * El reporte de BC se lee con el layout del pack común (AP-190). Se rechaza si no se puede leer con él o si no trae
     * ninguna partida que se pueda cargar, porque retiraría la carga vigente sin sustituirla. Las excluidas por perfil
     * (CA-013-02) y las observadas, con línea y campo (CA-011-02, CA-012-01, CA-012-03), quedan en {@code metadatos}.
     */
    private EstadoArchivo validarReporteErp(ArchivoIngestado archivo, PackDesplegado comun) {
        ResultadoNormalizacion resultado;
        try {
            resultado = lectura.reporteErp(archivo.getRutaAlmacen(), archivo.getNombreOriginal(), comun);
        } catch (LecturaNoValida e) {
            return rechazar(archivo, comun, new LecturaRechazada(e), "partidas");
        }
        if (resultado.vouchers().isEmpty()) {
            return rechazar(
                    archivo,
                    comun,
                    new LecturaRechazada(
                            "El reporte no trae ninguna partida que se pueda cargar: " + resultado.totalExcluidos()
                                    + " excluidas y " + resultado.observadas().size() + " observadas",
                            resultado),
                    "partidas");
        }
        ObjectNode metadatos = JSON.createObjectNode();
        anotarRegistros(metadatos, resultado, "partidas");
        archivo.anotarMetadatos(metadatos.toString());
        return aceptar(archivo, comun, Map.of());
    }

    /**
     * Un estado de cuenta se lee con el layout del pack común (AP-226, AP-278) y tiene que traer al menos un
     * movimiento; llega con su banco receptor, que tiene que tener una cuenta registrada.
     */
    private EstadoArchivo validarEstadoCuenta(ArchivoIngestado archivo, PackDesplegado comun) {
        if (archivo.getBancoId() == null
                || catalogos.cuentaPrincipal(archivo.getBancoId()).isEmpty()) {
            return rechazar(archivo, "El banco receptor del estado de cuenta no tiene una cuenta registrada");
        }
        ResultadoNormalizacion resultado;
        try {
            resultado = lectura.estadoDeCuenta(archivo.getRutaAlmacen(), archivo.getNombreOriginal(), comun);
        } catch (LecturaNoValida e) {
            return rechazar(archivo, comun, new LecturaRechazada(e), "movimientos");
        }
        if (resultado.vouchers().isEmpty()) {
            return rechazar(
                    archivo,
                    comun,
                    new LecturaRechazada(
                            "El estado de cuenta no trae ningún movimiento que se pueda cargar: "
                                    + resultado.observadas().size() + " observados",
                            resultado),
                    "movimientos");
        }
        ObjectNode metadatos = JSON.createObjectNode();
        anotarRegistros(metadatos, resultado, "movimientos");
        archivo.anotarMetadatos(metadatos.toString());
        return aceptar(archivo, comun, Map.of());
    }

    /**
     * Carga los movimientos de un estado de cuenta validado en {@code partidas_estado_cuenta}, en la cuenta principal de
     * su banco receptor y una sola vez por cuenta (D-4; AP-226), y deja el archivo {@code PROCESADO}. Un movimiento que
     * no es crédito ni débito, o sin monto, no entra: queda contado en los metadatos.
     *
     * <p>Primero lee el archivo, después crea las particiones de sus meses, cada una en su transacción, y al final
     * registra todo en una sola transacción (HV-12): crear una partición dentro de la transacción que escribe puede
     * acabar en un interbloqueo con una corrida. La transacción que registra pide el turno de escritura y se repite si
     * PostgreSQL la aborta por un interbloqueo (AP-383).
     *
     * @return cuántos movimientos entraron
     */
    @Transactional(propagation = Propagation.NEVER)
    public int cargarEstadoCuenta(long archivoId) {
        EstadoDeCuentaLeido leido = Objects.requireNonNull(transaccion.execute(estado -> leerEstadoCuenta(archivoId)));
        particiones.asegurar(
                ParticionesMensuales.Tabla.PARTIDAS_ESTADO_CUENTA,
                leido.nuevos().stream().map(MovimientoNuevo::fecha).toList());
        return reintento.ejecutar(
                "Registrar los movimientos del estado de cuenta " + archivoId,
                () -> Objects.requireNonNull(transaccion.execute(estado -> registrarEstadoCuenta(leido))));
    }

    /** Los movimientos de un estado de cuenta, leídos antes de registrarlos. */
    private record EstadoDeCuentaLeido(long archivoId, long cuenta, List<MovimientoNuevo> nuevos, int descartados) {}

    private EstadoDeCuentaLeido leerEstadoCuenta(long archivoId) {
        ArchivoIngestado archivo = estadoDeCuenta(archivoId);
        // Solo se comprueba: el cambio de estado se registra con los movimientos
        EstadoArchivo.valueOf(archivo.getEstado()).pasarA(EstadoArchivo.PROCESANDO);
        long cuenta = catalogos
                .cuentaPrincipal(archivo.getBancoId())
                .orElseThrow(() -> new IllegalStateException("El banco receptor no tiene una cuenta registrada"));
        PackDesplegado comun = packs.comun()
                .filter(desplegado -> Objects.equals(desplegado.bankPackId(), archivo.getBankPackId()))
                .orElseThrow(() -> new IllegalStateException("El estado de cuenta " + archivoId
                        + " se validó con otro pack común: se carga solo con el pack con que se validó"));
        ResultadoNormalizacion resultado =
                lectura.estadoDeCuenta(archivo.getRutaAlmacen(), archivo.getNombreOriginal(), comun);
        List<MovimientoNuevo> nuevos = new ArrayList<>();
        int descartados = 0;
        for (ResultadoNormalizacion.VoucherNormalizado fila : resultado.vouchers()) {
            Optional<MovimientoNuevo> movimiento = movimiento(archivoId, cuenta, fila);
            if (movimiento.isPresent()) {
                nuevos.add(movimiento.get());
            } else {
                descartados++;
            }
        }
        return new EstadoDeCuentaLeido(archivoId, cuenta, nuevos, descartados);
    }

    private ArchivoIngestado estadoDeCuenta(long archivoId) {
        ArchivoIngestado archivo = archivos.findById(archivoId)
                .orElseThrow(() -> new IllegalArgumentException("No existe el archivo " + archivoId));
        if (TipoInsumo.valueOf(archivo.getTipo()) != TipoInsumo.ESTADO_CUENTA) {
            throw new IllegalArgumentException("El archivo " + archivoId + " no es un estado de cuenta");
        }
        return archivo;
    }

    private int registrarEstadoCuenta(EstadoDeCuentaLeido leido) {
        particiones.turnoParaEscribir();
        ArchivoIngestado archivo = estadoDeCuenta(leido.archivoId());
        archivo.cambiarEstado(EstadoArchivo.valueOf(archivo.getEstado())
                .pasarA(EstadoArchivo.PROCESANDO)
                .name());
        List<MovimientoNuevo> nuevos = leido.nuevos();
        // Ya las creó cargarEstadoCuenta: si falta alguna, se crea aquí, como antes de HV-12
        movimientos.asegurarParticiones(
                nuevos.stream().map(nuevo -> nuevo.fecha().withDayOfMonth(1)).collect(Collectors.toSet()));
        int entraron = movimientos.insertar(nuevos);
        BigDecimal creditos = nuevos.stream()
                .filter(nuevo -> CREDITO.equals(nuevo.tipo()))
                .map(MovimientoNuevo::valor)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        archivo.anotarNormalizacion(nuevos.size(), creditos);
        ObjectNode metadatos = archivo.getMetadatos() == null
                ? JSON.createObjectNode()
                : (ObjectNode) JSON.readTree(archivo.getMetadatos());
        metadatos
                .putObject(CARGA)
                .put("movimientos", entraron)
                .put("repetidos", nuevos.size() - entraron)
                .put("descartados", leido.descartados())
                .put("cuenta_bancaria_id", leido.cuenta());
        archivo.anotarMetadatos(metadatos.toString());
        archivo.cambiarEstado(
                EstadoArchivo.PROCESANDO.pasarA(EstadoArchivo.PROCESADO).name());
        archivo.anotarProcesado(reloj.ahora().atOffset(ZoneOffset.UTC));
        return entraron;
    }

    /** C es crédito y D, débito (AP-226); lo demás, o un monto que no es positivo, no es un movimiento que se cargue. */
    private static Optional<MovimientoNuevo> movimiento(
            long archivoId, long cuenta, ResultadoNormalizacion.VoucherNormalizado fila) {
        Optional<String> tipo = fila.texto("tipo_movimiento")
                .map(texto -> texto.strip().toUpperCase(Locale.ROOT))
                .map(texto -> switch (texto) {
                    case "C" -> CREDITO;
                    case "D" -> DEBITO;
                    default -> "";
                })
                .filter(texto -> !texto.isEmpty());
        Optional<BigDecimal> valor =
                fila.importe("monto_movimiento").map(Money::valor).map(BigDecimal::abs);
        Optional<LocalDate> fecha = fila.fecha("fecha_acreditacion");
        if (tipo.isEmpty() || valor.isEmpty() || valor.get().signum() <= 0 || fecha.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new MovimientoNuevo(
                archivoId,
                cuenta,
                fila.linea(),
                fecha.get(),
                tipo.get(),
                valor.get(),
                fila.texto("concepto").orElse(null),
                fila.texto("referencia_bancaria").orElse(null),
                fila.texto("numero_liquidacion_corto").orElse(null),
                JSON.valueToTree(fila.raw()).toString()));
    }

    /**
     * TRX-12 (FLN-04; AP-190): carga las partidas de un reporte de BC validado en {@code partidas_abiertas_erp}. Las
     * inserta por bloques, cada uno en su transacción y todavía no vigentes, con su identidad de negocio (DEC-006 §3);
     * al terminar, en una transacción, la carga pasa a vigente, las anteriores dejan de serlo y el archivo queda
     * {@code PROCESADO}. Si algo falla, el archivo queda {@code ERROR_PROCESO} y la carga puede reintentarse: lo ya
     * insertado no se duplica.
     *
     * @return {@code PROCESADO} o {@code ERROR_PROCESO}
     * @throws com.veris.conciliacion.core.comun.TransicionInvalida si el archivo no está {@code VALIDADO} ni
     *     {@code ERROR_PROCESO}
     * @throws CargaEnCurso si otra carga del reporte no ha terminado
     */
    @Transactional(propagation = Propagation.NEVER)
    public EstadoArchivo cargarReporteErp(long archivoId) {
        if (!cargaDelReporte.tryLock()) {
            throw new CargaEnCurso();
        }
        try {
            ReporteEnCarga reporte = Objects.requireNonNull(transaccion.execute(estado -> empezarCarga(archivoId)));
            try {
                return cargar(reporte);
            } catch (RuntimeException e) {
                LOG.error(
                        "ALERTA: falló la carga del reporte de BC {}; queda ERROR_PROCESO y puede reintentarse",
                        archivoId,
                        e);
                transaccion.executeWithoutResult(estado -> fallarCarga(archivoId, e));
                return EstadoArchivo.ERROR_PROCESO;
            }
        } finally {
            cargaDelReporte.unlock();
        }
    }

    /**
     * La subida de un reporte de BC, de la recepción a la carga, con el candado de la carga (HV-09; AP-358, D2): si otra
     * carga del reporte no ha terminado, no se registra nada y el usuario puede subirlo otra vez después sin que sea un
     * repetido. El candado es reentrante: {@link #cargarReporteErp} lo vuelve a tomar en el mismo hilo.
     *
     * @throws CargaEnCurso si otra carga del reporte no ha terminado
     */
    @Transactional(propagation = Propagation.NEVER)
    public <T> T conLaCargaDelReporte(Supplier<T> subida) {
        if (!cargaDelReporte.tryLock()) {
            throw new CargaEnCurso();
        }
        try {
            return subida.get();
        } finally {
            cargaDelReporte.unlock();
        }
    }

    /** Lo que la carga necesita del archivo, leído en la transacción que la empieza. */
    private record ReporteEnCarga(long archivoId, String ruta, String nombre, Long bankPackId) {}

    private ReporteEnCarga empezarCarga(long archivoId) {
        ArchivoIngestado archivo = archivos.findById(archivoId)
                .orElseThrow(() -> new IllegalArgumentException("No existe el archivo " + archivoId));
        if (TipoInsumo.valueOf(archivo.getTipo()) != TipoInsumo.PARTIDAS_ABIERTAS_ERP) {
            throw new IllegalArgumentException("El archivo " + archivoId + " no es un reporte de BC");
        }
        archivo.cambiarEstado(EstadoArchivo.valueOf(archivo.getEstado())
                .pasarA(EstadoArchivo.PROCESANDO)
                .name());
        return new ReporteEnCarga(
                archivo.getId(), archivo.getRutaAlmacen(), archivo.getNombreOriginal(), archivo.getBankPackId());
    }

    private EstadoArchivo cargar(ReporteEnCarga reporte) {
        PackDesplegado comun = packs.comun()
                .filter(desplegado -> Objects.equals(desplegado.bankPackId(), reporte.bankPackId()))
                .orElseThrow(() -> new IllegalStateException("El reporte " + reporte.archivoId()
                        + " se validó con el pack común " + reporte.bankPackId()
                        + ", que no es el desplegado: se carga solo con el pack con que se validó"));
        ResultadoNormalizacion resultado = lectura.reporteErp(reporte.ruta(), reporte.nombre(), comun);
        List<PartidaNueva> partidas = PartidasDelReporte.de(reporte.archivoId(), resultado);
        for (int desde = 0; desde < partidas.size(); desde += PARTIDAS_POR_BLOQUE) {
            List<PartidaNueva> bloque = partidas.subList(desde, Math.min(desde + PARTIDAS_POR_BLOQUE, partidas.size()));
            transaccion.executeWithoutResult(estado -> partidasErp.insertar(bloque));
        }
        return Objects.requireNonNull(transaccion.execute(estado -> cerrarCarga(reporte.archivoId(), resultado)));
    }

    private EstadoArchivo cerrarCarga(long archivoId, ResultadoNormalizacion resultado) {
        ArchivoIngestado archivo = archivos.findById(archivoId).orElseThrow();
        int retiradas = partidasErp.hacerVigente(archivoId);
        ResumenDeCarga resumen = partidasErp.resumen(archivoId);
        archivo.anotarNormalizacion(resumen.partidas(), resumen.monto());
        ObjectNode metadatos = archivo.getMetadatos() == null
                ? JSON.createObjectNode()
                : (ObjectNode) JSON.readTree(archivo.getMetadatos());
        metadatos
                .putObject(CARGA)
                .put("partidas", resumen.partidas())
                .put("no_unicas", resumen.noUnicas())
                .put("retiradas", retiradas)
                .put("identidad_regla", IdentidadDePartida.REGLA);
        archivo.anotarMetadatos(metadatos.toString());
        archivo.cambiarEstado(
                EstadoArchivo.PROCESANDO.pasarA(EstadoArchivo.PROCESADO).name());
        archivo.anotarProcesado(reloj.ahora().atOffset(ZoneOffset.UTC));
        if (resumen.noUnicas() > 0) {
            LOG.warn(
                    "El reporte de BC {} tiene {} partidas con la identidad repetida: su vale quedará en colisión (DEC-006)",
                    archivoId,
                    resumen.noUnicas());
        }
        auditar(
                archivo,
                "REPORTE_ERP_CARGADO",
                Map.of(
                        "partidas", Integer.toString(resumen.partidas()),
                        "no_unicas", Integer.toString(resumen.noUnicas()),
                        "excluidas", Integer.toString(resultado.totalExcluidos()),
                        "observadas", Integer.toString(resultado.observadas().size()),
                        "retiradas", Integer.toString(retiradas)));
        return EstadoArchivo.PROCESADO;
    }

    private void fallarCarga(long archivoId, RuntimeException causa) {
        ArchivoIngestado archivo = archivos.findById(archivoId).orElseThrow();
        archivo.anotarError(
                "La carga del reporte de BC falló (" + causa.getClass().getSimpleName()
                        + "): puede reintentarse; el detalle está en el registro de la aplicación");
        archivo.cambiarEstado(
                EstadoArchivo.PROCESANDO.pasarA(EstadoArchivo.ERROR_PROCESO).name());
    }

    /**
     * Lo que dejó la normalización de un archivo, en la transacción del paso {@code NORMALIZAR}. El archivo sigue
     * {@code VALIDADO}: pasa a {@code PROCESADO} con la corrida (pieza 6; AP-189).
     *
     * @param resumen lo que se añade a sus metadatos bajo {@code normalizacion}
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void anotarNormalizacion(long archivoId, int vouchers, BigDecimal monto, Map<String, Object> resumen) {
        ArchivoIngestado archivo = archivos.findById(archivoId)
                .orElseThrow(() -> new IllegalArgumentException("No existe el archivo " + archivoId));
        ObjectNode metadatos = archivo.getMetadatos() == null
                ? JSON.createObjectNode()
                : (ObjectNode) JSON.readTree(archivo.getMetadatos());
        metadatos.set(NORMALIZACION, JSON.valueToTree(resumen));
        archivo.anotarMetadatos(metadatos.toString());
        archivo.anotarNormalizacion(vouchers, monto);
    }

    private EstadoArchivo aceptar(ArchivoIngestado archivo, PackDesplegado pack) {
        return aceptar(archivo, pack, Map.of());
    }

    private EstadoArchivo aceptar(ArchivoIngestado archivo, PackDesplegado pack, Map<String, String> contexto) {
        archivo.sellarConPack(pack.bankPackId());
        archivo.cambiarEstado(EstadoArchivo.VALIDADO.name());
        Map<String, String> completo = new LinkedHashMap<>(contexto);
        completo.put("bank_pack_id", Long.toString(pack.bankPackId()));
        auditar(archivo, "ARCHIVO_VALIDADO", completo);
        LOG.info(
                "Archivo {} validado (RLG-06): tipo {}, pack {}",
                archivo.getId(),
                archivo.getTipo(),
                pack.bankPackId());
        return EstadoArchivo.VALIDADO;
    }

    /**
     * Rechaza un archivo y guarda qué filas hay que revisar, con línea y motivo y sin su contenido (BDD-39; AP-541), y el
     * pack con que se leyó, para poder mostrar las filas. No lo sella: un archivo rechazado no lo usa ninguna corrida.
     */
    private EstadoArchivo rechazar(
            ArchivoIngestado archivo, PackDesplegado pack, LecturaRechazada noValida, String utiles) {
        ObjectNode metadatos = archivo.getMetadatos() == null
                ? JSON.createObjectNode()
                : (ObjectNode) JSON.readTree(archivo.getMetadatos());
        noValida.resultado().ifPresent(resultado -> anotarRegistros(metadatos, resultado, utiles));
        if (!noValida.filas().isEmpty()) {
            ArrayNode observadas =
                    metadatos.putObject(IngestaQueryService.REGISTROS).putArray("observadas");
            noValida.filas()
                    .forEach(f -> observadas.addObject().put("linea", f.linea()).put("motivo", f.motivo()));
        }
        if (metadatos.has(IngestaQueryService.REGISTROS)) {
            metadatos.put(FilasObservadasQueryService.PACK_DE_LECTURA, pack.bankPackId());
            archivo.anotarMetadatos(metadatos.toString());
        }
        return rechazar(archivo, noValida.motivo());
    }

    private EstadoArchivo rechazar(ArchivoIngestado archivo, String motivo) {
        archivo.anotarError(motivo);
        archivo.cambiarEstado(EstadoArchivo.RECHAZADO.name());
        auditar(archivo, "ARCHIVO_RECHAZADO", Map.of("motivo", motivo));
        // Sin el motivo: puede nombrar el archivo (RLG-06). Consta en el archivo y en su auditoría
        LOG.info("Archivo {} rechazado (RLG-06): tipo {}", archivo.getId(), archivo.getTipo());
        return EstadoArchivo.RECHAZADO;
    }

    /**
     * Anula un archivo y los que salieron de él, que son la misma entrega (AP-219, provisional hasta Q-65), y retira lo
     * que la ingesta cargó de ellos: un archivo anulado no se usa para nada (AP-321). Las partidas del reporte de BC dejan
     * de ser vigentes y los movimientos del estado de cuenta quedan anulados. Cada archivo queda en la auditoría con el
     * motivo, quién lo anuló y lo que se retiró. Lo que otros dueños sacaron de ellos lo retira {@link AnulacionService}.
     *
     * @return los archivos anulados
     * @throws java.util.NoSuchElementException si el archivo no existe
     * @throws ArchivoNoAnulable si alguno ya lo usó una corrida completada o tiene un movimiento conciliado con el banco
     * @throws com.veris.conciliacion.core.comun.TransicionInvalida si alguno está en un estado que no se anula
     */
    @Transactional
    public List<Long> anular(long archivoId, String motivo, long usuarioId) {
        ArchivoIngestado archivo = archivos.findById(archivoId)
                .orElseThrow(() -> new java.util.NoSuchElementException("No existe el archivo " + archivoId));
        List<ArchivoIngestado> afectados = new ArrayList<>();
        afectados.add(archivo);
        archivos.findByArchivoPadreIdOrderById(archivoId).stream()
                .filter(hijo -> !EstadoArchivo.ANULADO.name().equals(hijo.getEstado()))
                .forEach(afectados::add);
        List<Long> ids = afectados.stream().map(ArchivoIngestado::getId).toList();
        if (corridas.algunoEnCorridaCompletada(ids)) {
            throw ArchivoNoAnulable.porCorrida(archivoId);
        }
        if (movimientos.algunoConciliado(ids)) {
            throw ArchivoNoAnulable.porCruceConfirmado(archivoId);
        }
        for (ArchivoIngestado afectado : afectados) {
            EstadoArchivo.valueOf(afectado.getEstado()).pasarA(EstadoArchivo.ANULADO);
            afectado.cambiarEstado(EstadoArchivo.ANULADO.name());
            archivos.save(afectado);
            Map<String, String> contexto = new LinkedHashMap<>();
            contexto.put("tipo", afectado.getTipo());
            contexto.put("motivo", motivo);
            contexto.put("anulado_con", Long.toString(archivoId));
            int partidas = partidasErp.retirar(afectado.getId());
            if (partidas > 0) {
                contexto.put("partidas_retiradas", Integer.toString(partidas));
            }
            int anulados = movimientos.anularDelArchivo(afectado.getId());
            if (anulados > 0) {
                contexto.put("movimientos_anulados", Integer.toString(anulados));
            }
            auditoria.registrar(usuarioId, "ARCHIVO_ANULADO", TABLA, afectado.getId(), contexto);
        }
        return ids;
    }

    private void auditar(ArchivoIngestado archivo, String accion, Map<String, String> contexto) {
        Map<String, String> completo = new LinkedHashMap<>(contexto);
        completo.put("tipo", archivo.getTipo());
        auditoria.registrar(archivo.getCreatedBy(), accion, TABLA, archivo.getId(), completo);
    }

    private Optional<PackDesplegado> packDe(ArchivoIngestado archivo) {
        if (TipoInsumo.valueOf(archivo.getTipo()).usaPackComun()) {
            return packs.comun();
        }
        return catalogos.codigoDeBanco(archivo.getBancoId()).flatMap(packs::packDe);
    }

    private FormatoArchivo formatoDe(String ruta) {
        try (InputStream contenido = almacen.abrir(ruta)) {
            return FormatoArchivo.de(contenido.readNBytes(FormatoArchivo.BYTES_DE_FIRMA));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Cómo se reconocen los archivos de un ZIP: de liquidación, los que cumplen el patrón de nombre de un layout del
     * pack; deshabilitados, los que el pack excluye aunque lo cumplan (AP-253).
     */
    private static ExpansionZip.Criterio criterio(PackDesplegado pack) {
        List<LayoutDelPack> layouts = layoutsDeLiquidacion(pack);
        return new ExpansionZip.Criterio(
                nombre -> motivoDeshabilitado(pack, nombre).isPresent(),
                nombre -> layouts.stream().anyMatch(layout -> layout.admiteNombre(nombre)));
    }

    /** Por qué el pack no procesa un archivo de liquidación con este nombre; vacío si lo procesa. */
    private static Optional<String> motivoDeshabilitado(PackDesplegado pack, String nombre) {
        return layoutsDeLiquidacion(pack).stream()
                .map(layout -> layout.motivoDeshabilitado(nombre))
                .flatMap(Optional::stream)
                .findFirst();
    }

    private static List<LayoutDelPack> layoutsDeLiquidacion(PackDesplegado pack) {
        return pack.pack().layouts().stream()
                .filter(layout -> layout.rol() == RolLayout.LIQUIDACION_ADQUIRENTE)
                .toList();
    }

    /** El nombre con que llegó, como dato: sin ruta, sin caracteres de control y acotado (SEC-051). */
    static String nombreComoDato(String nombre) {
        String base = nombre.substring(Math.max(nombre.lastIndexOf('/'), nombre.lastIndexOf('\\')) + 1);
        String limpio = base.codePoints()
                .filter(c -> !Character.isISOControl(c))
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
                .toString()
                .strip();
        if (limpio.isEmpty()) {
            return SIN_NOMBRE;
        }
        return limpio.codePointCount(0, limpio.length()) > LARGO_MAXIMO_NOMBRE
                ? limpio.substring(0, limpio.offsetByCodePoints(0, LARGO_MAXIMO_NOMBRE))
                : limpio;
    }

    /**
     * El dueño del estado de cuenta solo cambia su estado de conciliación (V002; RF-051): al confirmar un cruce, el
     * movimiento queda conciliado (AP-226).
     *
     * @return si cambió
     */
    @Transactional
    public boolean conciliarMovimiento(long movimientoId) {
        return movimientos.cambiarEstado(movimientoId, "PENDIENTE", "CONCILIADA");
    }
}
