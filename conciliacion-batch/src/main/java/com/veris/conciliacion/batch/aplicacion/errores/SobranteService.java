package com.veris.conciliacion.batch.aplicacion.errores;

import com.veris.conciliacion.batch.aplicacion.auditoria.AuditoriaService;
import com.veris.conciliacion.batch.aplicacion.corte.CorteQueryService;
import com.veris.conciliacion.batch.aplicacion.voucher.EstadoVoucherService;
import com.veris.conciliacion.batch.persistencia.errores.ErrorConciliacionRepository;
import com.veris.conciliacion.batch.persistencia.errores.SobranteRepository;
import com.veris.conciliacion.batch.persistencia.errores.SobranteRepository.SobranteFila;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** El dueño de {@code sobrantes} (CMP-EXC): derivarlos y devolverlos a errores (FLN-09; AP-225). */
@Service
public class SobranteService {

    private static final String TABLA = "sobrantes";
    private static final String REGISTRADO = "REGISTRADO";

    /** Un sobrante derivado y el estado en que queda. */
    public record Derivado(long sobranteId, String estado) {}

    private final SobranteRepository sobrantes;
    private final ErrorConciliacionRepository errores;
    private final CorteQueryService cortes;
    private final EstadoVoucherService estados;
    private final AuditoriaService auditoria;

    public SobranteService(
            SobranteRepository sobrantes,
            ErrorConciliacionRepository errores,
            CorteQueryService cortes,
            EstadoVoucherService estados,
            AuditoriaService auditoria) {
        this.sobrantes = sobrantes;
        this.errores = errores;
        this.cortes = cortes;
        this.estados = estados;
        this.auditoria = auditoria;
    }

    /**
     * Confirma de forma idempotente la derivación de sobrantes ya registrados (OPA-036; AP-225): quedan elegibles para
     * la plantilla de otras cuentas por pagar, que llega con la exportación.
     *
     * @throws ErrorNoTratable si alguno no existe o ya no está registrado: no se confirma ninguno
     */
    @Transactional(readOnly = true)
    public List<Derivado> derivar(List<Long> sobranteIds) {
        List<Derivado> derivados = new ArrayList<>();
        for (long id : sobranteIds) {
            SobranteFila sobrante =
                    sobrantes.porId(id).orElseThrow(() -> new ErrorNoTratable("No existe el sobrante " + id));
            if (!REGISTRADO.equals(sobrante.estado())) {
                throw new ErrorNoTratable("El sobrante " + id + " está " + sobrante.estado() + ": no se deriva");
            }
            derivados.add(new Derivado(id, sobrante.estado()));
        }
        return derivados;
    }

    /**
     * Devuelve un sobrante a errores (OPA-037): se anula y su vale vuelve a la bandeja con un error nuevo, con el motivo
     * y el corte del de origen (AP-028; AP-225). Solo uno registrado, que no se exportó.
     *
     * @return el id del error nuevo
     * @throws ErrorNoTratable si no se puede devolver
     */
    @Transactional
    public long devolverAErrores(long sobranteId, String motivo, long usuarioId) {
        SobranteFila sobrante = sobrantes
                .porId(sobranteId)
                .orElseThrow(() -> new ErrorNoTratable("No existe el sobrante " + sobranteId));
        if (sobrante.errorId() == null) {
            throw new ErrorNoTratable("El sobrante " + sobranteId + " no tiene un error de origen al que volver");
        }
        boolean cerrado = sobrante.corteId() != null
                && cortes.porId(sobrante.corteId())
                        .map(corte -> "CERRADO".equals(corte.estado()))
                        .orElse(false);
        if (cerrado) {
            throw new ErrorNoTratable("El corte " + sobrante.corteId() + " está cerrado: solo se consulta");
        }
        if (!sobrantes.anular(sobranteId)) {
            throw new ErrorNoTratable(
                    "El sobrante " + sobranteId + " está " + sobrante.estado() + ": solo se devuelve uno registrado");
        }
        estados.devolverAErrores(List.of(sobrante.transaccionId()));
        long nuevo = errores.abrirDePersona(sobrante.errorId(), "Devuelto de sobrante: " + motivo);
        auditoria.registrar(
                usuarioId,
                "SOBRANTE_DEVUELTO_A_ERRORES",
                TABLA,
                sobranteId,
                Map.of("motivo", motivo, "error_id", Long.toString(nuevo)));
        return nuevo;
    }
}
