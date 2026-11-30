package com.veris.conciliacion.batch.aplicacion.ingesta;

import com.veris.conciliacion.batch.aplicacion.auditoria.AuditoriaService;
import com.veris.conciliacion.batch.aplicacion.catalogos.CatalogoQueryService;
import com.veris.conciliacion.batch.aplicacion.corte.CorteService;
import com.veris.conciliacion.batch.aplicacion.parametros.BankPackQueryService;
import com.veris.conciliacion.batch.aplicacion.parametros.PackDesplegado;
import com.veris.conciliacion.batch.configuracion.PropiedadesEntrada;
import com.veris.conciliacion.batch.persistencia.ingesta.ArchivoIngestado;
import com.veris.conciliacion.batch.persistencia.ingesta.ArchivoIngestado.Copia;
import com.veris.conciliacion.batch.persistencia.ingesta.ArchivoIngestado.Procedencia;
import com.veris.conciliacion.batch.persistencia.ingesta.ArchivoIngestadoRepository;
import com.veris.conciliacion.core.calendar.SemanaDeCorte;
import com.veris.conciliacion.core.pack.LayoutDelPack;
import com.veris.conciliacion.core.pack.RolLayout;
import com.veris.conciliacion.core.parsing.LecturaNoValida;
import com.veris.conciliacion.core.parsing.ResultadoNormalizacion;
import com.veris.conciliacion.core.puertos.AlmacenArchivos;
import com.veris.conciliacion.core.puertos.AlmacenArchivos.AlmacenNoDisponible;
import com.veris.conciliacion.core.puertos.AlmacenArchivos.ArchivoAlmacenado;
import com.veris.conciliacion.core.puertos.AlmacenArchivos.ArchivoDemasiadoGrande;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * La ingesta de archivos (CMP-ING; BACKEND_COMPONENT_DESIGN §3.1): recibir (TRX-01) y validar (TRX-02), en dos
 * transacciones. Todo archivo es no confiable (DEC-014): su copia se guarda antes de nada, su formato se comprueba por
 * el contenido y su nombre es solo un dato.
 */
@Service
public class IngestaService {

    private static final Logger LOG = LoggerFactory.getLogger(IngestaService.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String TABLA = "archivos_ingestados";
    private static final String SIN_NOMBRE = "sin-nombre";
    private static final int LARGO_MAXIMO_NOMBRE = 255;
    /** El campo canónico de la fecha del vale: el corte es la semana de la más reciente (AP-188). */
    private static final String FECHA_DEL_VALE = "fecha_vale";

    private static final String NORMALIZACION = "normalizacion";

    private final AlmacenArchivos almacen;
    private final ArchivoIngestadoRepository archivos;
    private final CatalogoQueryService catalogos;
    private final BankPackQueryService packs;
    private final AuditoriaService auditoria;
    private final PropiedadesEntrada limites;
    private final LecturaDeLiquidacion lectura;
    private final CorteService cortes;

    public IngestaService(
            AlmacenArchivos almacen,
            ArchivoIngestadoRepository archivos,
            CatalogoQueryService catalogos,
            BankPackQueryService packs,
            AuditoriaService auditoria,
            PropiedadesEntrada limites,
            LecturaDeLiquidacion lectura,
            CorteService cortes) {
        this.almacen = almacen;
        this.archivos = archivos;
        this.catalogos = catalogos;
        this.packs = packs;
        this.auditoria = auditoria;
        this.limites = limites;
        this.lectura = lectura;
        this.cortes = cortes;
    }

    /**
     * TRX-01: guarda una copia idéntica (CA-002-01) y registra el archivo como {@code RECIBIDO}. Un archivo idéntico a
     * uno anterior no se registra otra vez (CA-002-03), y uno que supera el tamaño máximo no se guarda (SEC-050).
     */
    @Transactional
    public ResultadoRecepcion recibir(EntradaArchivo entrada) {
        String nombre = nombreComoDato(entrada.nombre());
        Optional<Long> bancoId = entrada.tipo().usaPackComun()
                ? Optional.empty()
                : Optional.ofNullable(entrada.bancoCodigo()).flatMap(catalogos::idDeBanco);
        if (!entrada.tipo().usaPackComun() && bancoId.isEmpty()) {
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
            return new ResultadoRecepcion.DemasiadoGrande(e.limiteBytes());
        } catch (AlmacenNoDisponible e) {
            LOG.error(
                    "ALERTA: no se pudo guardar la copia de un archivo {}; no se procesa (CA-002-04)",
                    entrada.origen(),
                    e);
            return new ResultadoRecepcion.NoGuardado(e.getMessage());
        }
        Optional<ArchivoIngestado> original = archivos.findByHashSha256(almacenado.huella());
        if (original.isPresent()) {
            auditoria.registrar(
                    entrada.usuarioId(),
                    "ARCHIVO_DUPLICADO",
                    TABLA,
                    original.get().getId(),
                    Map.of("nombre", nombre, "origen", entrada.origen().name()));
            return new ResultadoRecepcion.Duplicado(
                    original.get().getId(), original.get().getRecibidoAt());
        }
        ArchivoIngestado archivo = registrar(
                new Copia(nombre, almacenado.ruta(), almacenado.huella(), almacenado.tamanoBytes(), null),
                new Procedencia(
                        bancoId.orElse(null),
                        entrada.tipo().name(),
                        entrada.origen().name(),
                        entrada.usuarioId()),
                Map.of());
        return new ResultadoRecepcion.Recibido(archivo.getId());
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
            case ZIP -> expandir(archivo, pack.get());
            case OTRO ->
                rechazar(
                        archivo, "El contenido no es un Excel 97-2003 ni un ZIP, diga lo que diga su nombre (SEC-053)");
        };
    }

    private EstadoArchivo expandir(ArchivoIngestado zip, PackDesplegado pack) {
        if (TipoInsumo.valueOf(zip.getTipo()) != TipoInsumo.LIQUIDACION) {
            return rechazar(zip, "Solo una liquidación puede llegar en un ZIP");
        }
        List<ExpansionZip.Miembro> miembros;
        try (InputStream contenido = almacen.abrir(zip.getRutaAlmacen())) {
            miembros = ExpansionZip.expandir(contenido, zip.getTamanoBytes(), limites, esLiquidacion(pack), almacen);
        } catch (ExpansionZip.ZipNoValido e) {
            return rechazar(zip, e.getMessage());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        ArrayNode detalle = JSON.createArrayNode();
        int utiles = 0;
        for (ExpansionZip.Miembro miembro : miembros) {
            ObjectNode fila =
                    detalle.addObject().put("nombre", miembro.nombre()).put("tamano_bytes", miembro.tamanoBytes());
            if (miembro.clase() == ExpansionZip.Clase.LIQUIDACION) {
                utiles += registrarMiembro(zip, pack, miembro, fila) ? 1 : 0;
            } else {
                fila.put("estado", miembro.clase().name());
            }
        }
        zip.anotarMetadatos(JSON.createObjectNode().set("miembros", detalle).toString());
        if (utiles == 0) {
            return rechazar(zip, "El ZIP no trae ningún Excel de liquidación válido que no se hubiera recibido ya");
        }
        return aceptar(zip, pack);
    }

    /** Un Excel de liquidación del ZIP: repetido, o archivo hijo validado o rechazado. Dice si sirve. */
    private boolean registrarMiembro(
            ArchivoIngestado zip, PackDesplegado pack, ExpansionZip.Miembro miembro, ObjectNode fila) {
        ArchivoAlmacenado copia = miembro.almacenado();
        Optional<ArchivoIngestado> repetido = archivos.findByHashSha256(copia.huella());
        if (repetido.isPresent()) {
            auditoria.registrar(
                    zip.getCreatedBy(),
                    "ARCHIVO_DUPLICADO",
                    TABLA,
                    repetido.get().getId(),
                    Map.of("nombre", miembro.nombre(), "zip_id", Long.toString(zip.getId())));
            fila.put("estado", "REPETIDO").put("archivo_id", repetido.get().getId());
            return false;
        }
        ArchivoIngestado hijo = registrar(
                new Copia(miembro.nombre(), copia.ruta(), copia.huella(), copia.tamanoBytes(), zip.getId()),
                zip.procedencia(),
                Map.of("zip_id", Long.toString(zip.getId())));
        EstadoArchivo estado = formatoDe(hijo.getRutaAlmacen()) == FormatoArchivo.EXCEL_97
                ? validarExcel(hijo, pack)
                : rechazar(hijo, "El contenido no es un Excel 97-2003, diga lo que diga su nombre (SEC-053)");
        fila.put("estado", estado.name()).put("archivo_id", hijo.getId());
        return estado == EstadoArchivo.VALIDADO;
    }

    private ArchivoIngestado registrar(Copia copia, Procedencia procedencia, Map<String, String> contexto) {
        ArchivoIngestado archivo =
                archivos.save(new ArchivoIngestado(copia, procedencia, EstadoArchivo.RECIBIDO.name()));
        Map<String, String> completo = new LinkedHashMap<>(contexto);
        completo.put("origen", procedencia.origen());
        auditar(archivo, "ARCHIVO_INGESTADO", completo);
        return archivo;
    }

    /**
     * Un Excel: si es una liquidación, se lee con el layout de su pack. Se rechaza si no se puede leer con él
     * (CA-015-03) o si un bloque no cuadra (AP-188 b); si no, se le asegura el corte de la semana de su vale más
     * reciente (AP-188). Las filas apartadas u observadas quedan en {@code metadatos}, con línea y motivo y sin su
     * contenido (BDD-39; AP-189).
     */
    private EstadoArchivo validarExcel(ArchivoIngestado archivo, PackDesplegado pack) {
        if (TipoInsumo.valueOf(archivo.getTipo()) != TipoInsumo.LIQUIDACION) {
            return aceptar(archivo, pack, Map.of());
        }
        ResultadoNormalizacion resultado;
        try {
            resultado = lectura.leer(archivo.getRutaAlmacen(), archivo.getNombreOriginal(), pack);
        } catch (LecturaNoValida e) {
            return rechazar(archivo, e.getMessage());
        }
        if (!resultado.cuadra()) {
            return rechazar(
                    archivo,
                    "El total de un bloque no cuadra con su detalle (AP-188 b): "
                            + String.join("; ", resultado.descuadres()));
        }
        Optional<LocalDate> fecha = resultado.fechaMasReciente(FECHA_DEL_VALE);
        if (fecha.isEmpty()) {
            return rechazar(archivo, "El archivo no trae ningún voucher con fecha del vale que se pueda normalizar");
        }
        Optional<DayOfWeek> dia = pack.pack().diaDeCorte();
        if (dia.isEmpty()) {
            return rechazar(archivo, "El pack del banco no declara su día de corte (calendario.corte.dia)");
        }
        SemanaDeCorte semana = SemanaDeCorte.que(fecha.get(), dia.get());
        long corteId = cortes.asegurarCorte(archivo.getBancoId(), semana);
        archivo.anotarMetadatos(metadatosDeLectura(resultado, corteId, semana).toString());
        if (!resultado.apartados().isEmpty() || !resultado.observadas().isEmpty()) {
            LOG.warn(
                    "El archivo {} tiene {} filas apartadas y {} observadas: constan en sus metadatos",
                    archivo.getId(),
                    resultado.apartados().size(),
                    resultado.observadas().size());
        }
        return aceptar(archivo, pack, Map.of(IngestaQueryService.CORTE, Long.toString(corteId)));
    }

    private static ObjectNode metadatosDeLectura(ResultadoNormalizacion resultado, long corteId, SemanaDeCorte semana) {
        ObjectNode metadatos = JSON.createObjectNode();
        metadatos.put(IngestaQueryService.CORTE, corteId);
        metadatos
                .putObject("corte")
                .put("desde", semana.desde().toString())
                .put("hasta", semana.hasta().toString());
        ObjectNode registros = metadatos.putObject("registros");
        registros.put("leidos", resultado.registrosLeidos());
        registros.put("vouchers", resultado.vouchers().size());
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
        return metadatos;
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
        return EstadoArchivo.VALIDADO;
    }

    private EstadoArchivo rechazar(ArchivoIngestado archivo, String motivo) {
        archivo.anotarError(motivo);
        archivo.cambiarEstado(EstadoArchivo.RECHAZADO.name());
        auditar(archivo, "ARCHIVO_RECHAZADO", Map.of("motivo", motivo));
        return EstadoArchivo.RECHAZADO;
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

    /** Los archivos de un ZIP que son de liquidación: los que cumplen el patrón de nombre de un layout del pack. */
    private static Predicate<String> esLiquidacion(PackDesplegado pack) {
        List<LayoutDelPack> layouts = pack.pack().layouts().stream()
                .filter(layout -> layout.rol() == RolLayout.LIQUIDACION_ADQUIRENTE)
                .toList();
        return nombre -> layouts.stream().anyMatch(layout -> layout.admiteNombre(nombre));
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
}
