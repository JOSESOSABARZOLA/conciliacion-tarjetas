package com.veris.conciliacion.batch.aplicacion.voucher;

import com.veris.conciliacion.batch.persistencia.voucher.LiquidacionRepository;
import com.veris.conciliacion.batch.persistencia.voucher.LiquidacionRepository.LiquidacionExistente;
import com.veris.conciliacion.batch.persistencia.voucher.LiquidacionRepository.NuevaLiquidacion;
import com.veris.conciliacion.core.parsing.ResultadoNormalizacion.LiquidacionNormalizada;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** El dueño de la creación de {@code liquidaciones} (CMP-NOR; MODULE_RESPONSIBILITIES §5). */
@Service
public class LiquidacionService {

    /** Una liquidación que ya llegó en otro archivo: la normalización de este se detiene (RNF-050). */
    public static final class LiquidacionDeOtroArchivo extends RuntimeException {

        private static final long serialVersionUID = 1L;

        LiquidacionDeOtroArchivo(String numero, long archivoId) {
            super("La liquidación " + numero + " ya llegó en el archivo " + archivoId);
        }
    }

    /** Dónde va la liquidación: su banco, su archivo y su corte. */
    public record Destino(long bancoId, long archivoId, long corteId, LocalDate fechaCorte) {}

    private final LiquidacionRepository liquidaciones;

    public LiquidacionService(LiquidacionRepository liquidaciones) {
        this.liquidaciones = liquidaciones;
    }

    /**
     * Registra las liquidaciones de un archivo, en la transacción de quien lo pide, con estado {@code ABIERTA}. Volver a
     * registrar las del mismo archivo reutiliza las que ya están.
     *
     * @return el id de cada una, por número de liquidación y marca
     * @throws LiquidacionDeOtroArchivo si una ya llegó en otro archivo
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Map<List<String>, Long> registrar(Destino destino, List<LiquidacionNormalizada> normalizadas) {
        Map<List<String>, Long> ids = new LinkedHashMap<>();
        for (LiquidacionNormalizada liquidacion : normalizadas) {
            String marca = liquidacion.marca().orElse(null);
            Optional<Long> nueva = liquidaciones.insertarSiNoExiste(new NuevaLiquidacion(
                    destino.bancoId(),
                    destino.archivoId(),
                    destino.corteId(),
                    liquidacion.numeroLiquidacion(),
                    marca,
                    destino.fechaCorte(),
                    liquidacion.totalBruto().valor(),
                    liquidacion.totalComision().valor(),
                    liquidacion.totalIva().valor(),
                    liquidacion.totalRenta().valor(),
                    liquidacion.totalNeto().valor(),
                    liquidacion.fechaPago().orElse(null)));
            long id = nueva.orElseGet(() -> existente(destino, liquidacion.numeroLiquidacion(), marca));
            ids.put(clave(liquidacion.numeroLiquidacion(), liquidacion.marca()), id);
        }
        return ids;
    }

    /** La clave de una liquidación dentro de un archivo: su número y su marca, vacía si no la tiene. */
    public static List<String> clave(String numeroLiquidacion, Optional<String> marca) {
        return List.of(numeroLiquidacion, marca.orElse(""));
    }

    private long existente(Destino destino, String numero, String marca) {
        LiquidacionExistente existente = liquidaciones
                .buscar(destino.bancoId(), numero, marca)
                .orElseThrow(() -> new IllegalStateException("La liquidación " + numero + " no se insertó ni existe"));
        if (existente.archivoId() != destino.archivoId()) {
            throw new LiquidacionDeOtroArchivo(numero, existente.archivoId());
        }
        return existente.id();
    }

    /** Las de archivos anulados (AP-321): las abiertas quedan anuladas y su número se puede volver a recibir. */
    @Transactional
    public int anularDeArchivos(List<Long> archivos) {
        return liquidaciones.anularDeArchivos(archivos);
    }

    /** Al confirmar su cruce con el estado de cuenta (AP-226): conciliada con el banco y con su fecha de pago real. */
    @Transactional
    public boolean conciliarConBanco(long liquidacionId, LocalDate fechaPagoReal) {
        return liquidaciones.conciliarConBanco(liquidacionId, fechaPagoReal);
    }
}
