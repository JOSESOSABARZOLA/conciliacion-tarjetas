package com.veris.conciliacion.batch.aplicacion.ingesta;

import com.veris.conciliacion.batch.aplicacion.parametros.BankPackQueryService;
import com.veris.conciliacion.batch.persistencia.ingesta.ArchivoIngestadoRepository;
import com.veris.conciliacion.core.parsing.LecturaNoValida;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Los textos del reporte de cuentas por cobrar que el motor no guarda porque traen datos personales (PM-08; AP-188).
 * Solo los piden los archivos de cuentas por cobrar pendientes y procesadas de AX (AP-401, AP-492): se leen del original
 * en cada descarga, y no se guardan ni se escriben en el registro.
 */
@Service
public class TextosDelReporteQueryService {

    public static final String TEXTO_DE_LA_TRANSACCION = "Texto de la transacción";
    public static final String TEXTO_DE_LA_TRANSACCION_2 = "Texto de la transacción2";
    public static final String APROBADO_POR = "Aprobado por";

    private static final Set<String> COLUMNAS =
            Set.of(TEXTO_DE_LA_TRANSACCION, TEXTO_DE_LA_TRANSACCION_2, APROBADO_POR);

    private final ArchivoIngestadoRepository archivos;
    private final BankPackQueryService packs;
    private final LecturaDeExcel lectura;

    public TextosDelReporteQueryService(
            ArchivoIngestadoRepository archivos, BankPackQueryService packs, LecturaDeExcel lectura) {
        this.archivos = archivos;
        this.packs = packs;
        this.lectura = lectura;
    }

    /**
     * Los textos de unas líneas de una carga, por línea y columna.
     *
     * @return vacío si el original ya no se puede leer
     */
    @Transactional(readOnly = true)
    public Optional<Map<Integer, Map<String, String>>> textos(long cargaId, Set<Integer> lineas) {
        if (lineas.isEmpty()) {
            return Optional.of(Map.of());
        }
        try {
            return archivos.findById(cargaId)
                    .filter(archivo -> archivo.getRutaAlmacen() != null)
                    .flatMap(archivo -> packs.comun()
                            .map(comun ->
                                    lectura.columnasDelReporteErp(archivo.getRutaAlmacen(), comun, lineas, COLUMNAS)));
        } catch (LecturaNoValida | UncheckedIOException noSeLee) {
            return Optional.empty();
        }
    }
}
