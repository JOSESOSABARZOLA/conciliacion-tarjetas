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

    /** Los vales, de entre estos, con una diferencia aceptada que lleva al ERP el importe de AX (AP-367). */
    @Transactional(readOnly = true)
    public Set<Long> conImporteDeAx(List<Long> vouchers) {
        return matches.conRegla(vouchers, CruceService.REGLA_DIFERENCIA_IMPORTE_DE_AX);
    }

    /**
     * Las cuentas por cobrar de cada voucher cruzado, por voucher y en orden de id: una, o las varias líneas de una
     * partida en varias líneas (AP-364).
     */
    @Transactional(readOnly = true)
    public Map<Long, List<Long>> partidaDeCadaVoucher(List<Long> vouchers) {
        return matches.partidasVivas(vouchers);
    }

    /**
     * Las identidades de una carga del reporte ya cruzadas por otra corrida, o a mano: no entran en el universo de la
     * conciliación (DEC-006 p. 2 y 3; AP-293).
     */
    @Transactional(readOnly = true)
    public Set<String> identidadesCruzadasPorOtrasCorridas(long cargaId, long corridaId) {
        return matches.identidadesVivasDeOtrasCorridas(cargaId, corridaId);
    }

    /** Los vales que una corrida ya cruzó o propuso: la conciliación los vuelve a ver al clasificar (AP-293). */
    @Transactional(readOnly = true)
    public List<Long> valesCruzadosPor(long corridaId) {
        return matches.valesConCruceVivoDe(corridaId);
    }

    /** El cruce vivo de cada voucher, por voucher. */
    @Transactional(readOnly = true)
    public Map<Long, Long> cruceDeCadaVoucher(List<Long> vouchers) {
        return matches.matchesVivos(vouchers);
    }

    /** Las identidades de una carga del reporte ya cruzadas: un reproceso solo cruza con las libres (RF-044). */
    @Transactional(readOnly = true)
    public Set<String> identidadesCruzadas(long cargaId) {
        return matches.identidadesVivas(cargaId);
    }

    /**
     * Por vale de unos archivos, las cuentas por cobrar con las que una persona rechazó cruzarlo: ese par no se vuelve a
     * proponer (AP-264).
     */
    @Transactional(readOnly = true)
    public Map<Long, Set<String>> rechazadosDeLosArchivos(List<Long> archivos) {
        return matches.rechazadosDeLosArchivos(archivos);
    }

    /** Lo mismo, para unos vales por su id. */
    @Transactional(readOnly = true)
    public Map<Long, Set<String>> rechazadosDe(List<Long> vouchers) {
        return matches.rechazadosDe(vouchers);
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
