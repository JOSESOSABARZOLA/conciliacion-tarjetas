package com.veris.conciliacion.batch.aplicacion.cruce;

import com.veris.conciliacion.batch.persistencia.cruce.MatchRepository;
import com.veris.conciliacion.batch.persistencia.cruce.MatchRepository.CruceExactoNuevo;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.Conciliado;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** El dueño de {@code matches} (CMP-CRU; BACKEND_COMPONENT_DESIGN §3.3). */
@Service
public class CruceService {

    private final MatchRepository matches;

    public CruceService(MatchRepository matches) {
        this.matches = matches;
    }

    /**
     * Los cruces exactos de un bloque de la corrida, en su transacción (TRX-04). Cada uno guarda la regla con que se
     * obtuvo (CA-019-02) y la identidad de la cuenta por cobrar, que ya no podrá cruzarse con otro vale (DEC-006).
     *
     * @param regla el nivel del pack con que se cruzó
     */
    @Transactional
    public void registrarExactos(long corridaId, long bankPackId, String regla, List<Conciliado> cruces) {
        matches.insertarExactos(cruces.stream()
                .map(cruce -> new CruceExactoNuevo(
                        cruce.voucherId(),
                        cruce.partida().id(),
                        cruce.partida().identidadHash(),
                        regla,
                        bankPackId,
                        corridaId))
                .toList());
    }
}
