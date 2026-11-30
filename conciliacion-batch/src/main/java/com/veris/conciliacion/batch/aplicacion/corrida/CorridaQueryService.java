package com.veris.conciliacion.batch.aplicacion.corrida;

import com.veris.conciliacion.batch.aplicacion.parametros.BankPackQueryService;
import com.veris.conciliacion.batch.aplicacion.parametros.PackDesplegado;
import com.veris.conciliacion.batch.persistencia.corrida.CorridaRepository;
import com.veris.conciliacion.batch.persistencia.corrida.CorridaRepository.CorridaFila;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Consultas de las corridas. Solo lee. */
@Service
public class CorridaQueryService {

    private final CorridaRepository corridas;
    private final BankPackQueryService packs;

    public CorridaQueryService(CorridaRepository corridas, BankPackQueryService packs) {
        this.corridas = corridas;
        this.packs = packs;
    }

    /**
     * Lo que se selló en una corrida, para sus pasos.
     *
     * @param pack el pack sellado, que tiene que seguir desplegado
     * @param insumos los archivos que concilia
     */
    public record CorridaSellada(
            long id,
            long bancoId,
            PackDesplegado pack,
            long cargaReporteId,
            long corteId,
            String estado,
            List<Long> insumos) {}

    /**
     * @throws IllegalStateException si la corrida no existe o el pack sellado ya no está desplegado: la corrida se
     *     ejecuta con su pack o no se ejecuta (DOC-013 §3.1.6)
     */
    @Transactional(readOnly = true)
    public CorridaSellada sellada(long corridaId) {
        CorridaFila corrida = corridas.porId(corridaId)
                .orElseThrow(() -> new IllegalStateException("No existe la corrida " + corridaId));
        PackDesplegado pack = packs.porId(corrida.bankPackId())
                .orElseThrow(() -> new IllegalStateException("La corrida " + corridaId + " se selló con el pack "
                        + corrida.bankPackId() + ", que ya no está desplegado"));
        return new CorridaSellada(
                corrida.id(),
                corrida.bancoId(),
                pack,
                corrida.cargaReporteId(),
                corrida.corteId(),
                corrida.estado(),
                corridas.archivos(corridaId));
    }

    /** La última corrida completada de un corte y si cuadra su ecuación de control (DEC-007). */
    public record UltimaCorrida(long id, boolean cuadra) {}

    /** De ella depende poder exportar el corte (CA-024-02). */
    @Transactional(readOnly = true)
    public Optional<UltimaCorrida> ultimaCompletada(long corteId) {
        return corridas.ultimaCompletada(corteId).map(corrida -> new UltimaCorrida(corrida.id(), corrida.cuadra()));
    }

    @Transactional(readOnly = true)
    public boolean hayEnEjecucion(long corteId) {
        return corridas.hayEnEjecucion(corteId);
    }

    @Transactional(readOnly = true)
    public Optional<String> estado(long corridaId) {
        return corridas.porId(corridaId).map(CorridaFila::estado);
    }
}
