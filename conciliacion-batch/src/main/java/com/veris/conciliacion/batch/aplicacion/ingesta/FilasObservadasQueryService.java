package com.veris.conciliacion.batch.aplicacion.ingesta;

import com.veris.conciliacion.batch.aplicacion.parametros.BankPackQueryService;
import com.veris.conciliacion.batch.aplicacion.parametros.PackDesplegado;
import com.veris.conciliacion.batch.persistencia.ingesta.ArchivoIngestado;
import com.veris.conciliacion.batch.persistencia.ingesta.ArchivoIngestadoRepository;
import com.veris.conciliacion.core.pack.RolLayout;
import com.veris.conciliacion.core.parsing.LecturaNoValida;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Las filas de un archivo que la lectura dejó observadas o apartadas (OPA-082; HU-015, HU-016; AP-276), con su motivo y
 * su contenido. Los metadatos guardan la línea y el motivo, no el contenido (BDD-39): el contenido se lee del archivo
 * original guardado, tal como llegó, sin las columnas con datos personales (PM-08).
 */
@Service
public class FilasObservadasQueryService {

    /** Cuántas filas se devuelven como máximo; el total dice cuántas hay. */
    static final int MAXIMO = 500;

    public static final String OBSERVADA = "OBSERVADA";
    public static final String APARTADA = "APARTADA";
    /** Dónde guardan los metadatos del archivo los avisos de su lectura (AP-285). */
    static final String AVISOS = "avisos";
    /** Dónde guardan los metadatos los vales que hay que revisar en un bloque que no cuadra (AP-541). */
    static final String POR_REVISAR = "por_revisar";
    /** El pack con que se leyó un archivo rechazado, que no queda sellado con él (AP-541). */
    static final String PACK_DE_LECTURA = "pack_de_lectura";

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Map<String, RolLayout> ROL_DEL_TIPO = Map.of(
            TipoInsumo.LIQUIDACION.name(), RolLayout.LIQUIDACION_ADQUIRENTE,
            TipoInsumo.PARTIDAS_ABIERTAS_ERP.name(), RolLayout.PARTIDAS_ABIERTAS,
            TipoInsumo.ESTADO_CUENTA.name(), RolLayout.ESTADO_CUENTA);

    private final ArchivoIngestadoRepository archivos;
    private final BankPackQueryService packs;
    private final LecturaDeExcel lectura;

    public FilasObservadasQueryService(
            ArchivoIngestadoRepository archivos, BankPackQueryService packs, LecturaDeExcel lectura) {
        this.archivos = archivos;
        this.packs = packs;
        this.lectura = lectura;
    }

    /** Una celda de la fila, por el nombre de su columna. */
    public record Columna(String columna, String valor) {}

    /**
     * @param tipo {@value #OBSERVADA} o {@value #APARTADA}
     * @param contenido la fila tal como llegó; vacía si el archivo ya no se puede leer
     */
    public record FilaObservada(int fila, String tipo, String motivo, List<Columna> contenido) {}

    public record FilasObservadas(
            long archivoId,
            String nombre,
            String estado,
            Optional<String> motivoDelRechazo,
            int total,
            List<FilaObservada> filas) {}

    @Transactional(readOnly = true)
    public Optional<FilasObservadas> deArchivo(long archivoId) {
        return archivos.findById(archivoId).map(this::filasDe);
    }

    private FilasObservadas filasDe(ArchivoIngestado archivo) {
        List<FilaObservada> marcadas = marcadas(archivo.getMetadatos());
        List<FilaObservada> primeras = marcadas.stream().limit(MAXIMO).toList();
        Map<Integer, Map<String, String>> contenido =
                contenido(archivo, primeras.stream().map(FilaObservada::fila).collect(Collectors.toSet()));
        return new FilasObservadas(
                archivo.getId(),
                archivo.getNombreOriginal(),
                archivo.getEstado(),
                Optional.ofNullable(archivo.getErrorDetalle()),
                marcadas.size(),
                primeras.stream()
                        .map(fila -> new FilaObservada(
                                fila.fila(),
                                fila.tipo(),
                                fila.motivo(),
                                contenido.getOrDefault(fila.fila(), Map.of()).entrySet().stream()
                                        .map(celda -> new Columna(celda.getKey(), celda.getValue()))
                                        .toList()))
                        .toList());
    }

    /**
     * Las filas observadas y las apartadas de los metadatos, en orden de línea. Una fila con un aviso de la lectura (por
     * ejemplo, una fecha de pago que no es una fecha; AP-285) se muestra como observada: la analista tiene que verla,
     * aunque para la ecuación de registros ya cuente en otro sitio.
     */
    private static List<FilaObservada> marcadas(String metadatos) {
        List<FilaObservada> filas = new ArrayList<>();
        if (metadatos == null) {
            return filas;
        }
        JsonNode registros = JSON.readTree(metadatos).path("registros");
        agregar(filas, registros.path("observadas"), OBSERVADA);
        agregar(filas, registros.path("apartados"), APARTADA);
        agregar(filas, registros.path(AVISOS), OBSERVADA);
        agregar(filas, registros.path(POR_REVISAR), OBSERVADA);
        filas.sort(Comparator.comparingInt(FilaObservada::fila));
        return filas;
    }

    private static void agregar(List<FilaObservada> filas, JsonNode lista, String tipo) {
        lista.forEach(fila -> filas.add(new FilaObservada(
                fila.path("linea").asInt(), tipo, fila.path("motivo").stringValue(), List.of())));
    }

    /**
     * El pack con que se validó el archivo: el del liquidador para una liquidación; el común para el reporte de AX y el
     * estado de cuenta, si sigue siendo el mismo.
     */
    private Optional<PackDesplegado> pack(RolLayout rol, long bankPackId) {
        return rol == RolLayout.LIQUIDACION_ADQUIRENTE
                ? packs.porId(bankPackId)
                : packs.comun().filter(comun -> comun.bankPackId() == bankPackId);
    }

    /** El pack que lo selló o, si se rechazó, el que se usó para leerlo; nulo si no se llegó a leer con ninguno. */
    private static Long packDeLectura(ArchivoIngestado archivo) {
        if (archivo.getBankPackId() != null || archivo.getMetadatos() == null) {
            return archivo.getBankPackId();
        }
        JsonNode pack = JSON.readTree(archivo.getMetadatos()).path(PACK_DE_LECTURA);
        return pack.isNumber() ? pack.asLong() : null;
    }

    /** El contenido de las filas, leído del original; si ya no se puede leer, ninguno. */
    private Map<Integer, Map<String, String>> contenido(ArchivoIngestado archivo, Set<Integer> lineas) {
        RolLayout rol = ROL_DEL_TIPO.get(archivo.getTipo());
        Long packId = packDeLectura(archivo);
        if (lineas.isEmpty() || rol == null || packId == null || archivo.getRutaAlmacen() == null) {
            return Map.of();
        }
        try {
            return pack(rol, packId)
                    .map(pack ->
                            lectura.filas(archivo.getRutaAlmacen(), archivo.getNombreOriginal(), rol, pack, lineas))
                    .orElse(Map.of());
        } catch (LecturaNoValida | UncheckedIOException noSeLee) {
            return Map.of();
        }
    }
}
