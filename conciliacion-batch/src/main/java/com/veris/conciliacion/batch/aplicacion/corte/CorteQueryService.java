package com.veris.conciliacion.batch.aplicacion.corte;

import com.veris.conciliacion.batch.persistencia.corte.CorteRepository;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Consultas de los cortes. Solo lee. */
@Service
public class CorteQueryService {

    private final CorteRepository cortes;

    public CorteQueryService(CorteRepository cortes) {
        this.cortes = cortes;
    }

    /** Un corte de un banco, con su estado. */
    public record CorteDeBanco(long id, long bancoId, LocalDate fechaDesde, LocalDate fechaHasta, String estado) {}

    @Transactional(readOnly = true)
    public Optional<CorteDeBanco> porId(long corteId) {
        return cortes.porId(corteId)
                .map(corte -> new CorteDeBanco(
                        corte.id(), corte.bancoId(), corte.fechaDesde(), corte.fechaHasta(), corte.estado()));
    }

    /** El estado de cada corte pedido, por su id. */
    @Transactional(readOnly = true)
    public Map<Long, String> estados(Collection<Long> corteIds) {
        return corteIds.isEmpty() ? Map.of() : cortes.estados(corteIds);
    }

    /** Los cortes de un banco, del más reciente al más antiguo. */
    @Transactional(readOnly = true)
    public List<CorteDeBanco> delBanco(long bancoId) {
        return cortes.delBanco(bancoId).stream()
                .map(corte -> new CorteDeBanco(
                        corte.id(), corte.bancoId(), corte.fechaDesde(), corte.fechaHasta(), corte.estado()))
                .toList();
    }
}
