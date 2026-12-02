package com.veris.conciliacion.batch.aplicacion.cruce;

import com.veris.conciliacion.batch.persistencia.cruce.MatchRepository;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Consultas de los cruces. Solo lee. */
@Service
public class CruceQueryService {

    private final MatchRepository matches;

    public CruceQueryService(MatchRepository matches) {
        this.matches = matches;
    }

    /** La cuenta por cobrar de cada voucher cruzado, por voucher. */
    @Transactional(readOnly = true)
    public Map<Long, Long> partidaDeCadaVoucher(List<Long> vouchers) {
        return matches.partidasVivas(vouchers);
    }

    /**
     * Las identidades ya cruzadas con vales de otros archivos: no entran en el universo de la corrida de estos (DEC-006
     * p. 2 y 3).
     */
    @Transactional(readOnly = true)
    public Set<String> identidadesCruzadasFueraDe(List<Long> archivos) {
        return matches.identidadesVivasFueraDe(archivos);
    }

    /** El cruce vivo de cada voucher, por voucher. */
    @Transactional(readOnly = true)
    public Map<Long, Long> cruceDeCadaVoucher(List<Long> vouchers) {
        return matches.matchesVivos(vouchers);
    }

    /** Todas las identidades ya cruzadas: un reproceso solo cruza con las libres (RF-044). */
    @Transactional(readOnly = true)
    public Set<String> identidadesCruzadas() {
        return matches.identidadesVivas();
    }

    /** La corrida que hizo cada cruce, por cruce. */
    @Transactional(readOnly = true)
    public Map<Long, Long> corridaDeCadaCruce(List<Long> cruces) {
        return matches.corridasDe(cruces);
    }

    /** El estado del cruce vivo de cada voucher que tiene uno (VF-28: sin cruce y sin propuesta pendiente). */
    @Transactional(readOnly = true)
    public Map<Long, String> estadoDelCruceDeCadaVoucher(List<Long> vouchers) {
        return matches.estadosVivos(vouchers);
    }
}
