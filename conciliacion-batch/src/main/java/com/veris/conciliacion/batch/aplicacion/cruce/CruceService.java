package com.veris.conciliacion.batch.aplicacion.cruce;

import com.veris.conciliacion.batch.persistencia.cruce.MatchRepository;
import com.veris.conciliacion.batch.persistencia.cruce.MatchRepository.CruceNuevo;
import com.veris.conciliacion.core.matching.NivelDeCruce;
import com.veris.conciliacion.core.matching.PartidaCandidata;
import java.util.List;
import java.util.Map;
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
     * Un cruce que sale de la corrida.
     *
     * @param nivel el id del nivel del pack con que se obtuvo
     * @param propuesto si espera la confirmación de una persona (RB-26)
     * @param porImporte si se propone para resolver una colisión: era la única candidata con el importe del vale
     *     (AP-266)
     */
    public record CruceDeCorrida(
            long voucherId, PartidaCandidata partida, String nivel, boolean propuesto, boolean porImporte) {}

    /**
     * Los cruces de un bloque de la corrida, en su transacción (TRX-04). Cada uno guarda el nivel con que se obtuvo
     * (CA-019-02) y la identidad de la cuenta por cobrar, que ya no podrá cruzarse con otro vale (DEC-006). El de un
     * nivel que pide confirmación queda propuesto; el de un nivel débil nunca nace confirmado (D-3). El que se propone
     * por el importe se guarda débil aunque su nivel no lo sea: así la base exige que lo confirme una persona (AP-266).
     *
     * @param niveles los niveles del pack sellado en la corrida, por su id
     */
    @Transactional
    public void registrar(
            long corridaId, long bankPackId, Map<String, NivelDeCruce> niveles, List<CruceDeCorrida> cruces) {
        matches.insertar(cruces.stream()
                .map(cruce -> {
                    NivelDeCruce nivel = niveles.get(cruce.nivel());
                    if (nivel == null) {
                        throw new IllegalStateException(
                                "El nivel " + cruce.nivel() + " no está en el pack sellado en la corrida");
                    }
                    if (!cruce.propuesto() && (nivel.requiereConfirmacion() || cruce.porImporte())) {
                        throw new IllegalStateException("El cruce del vale " + cruce.voucherId()
                                + " pide confirmación: no puede nacer confirmado");
                    }
                    return new CruceNuevo(
                            cruce.voucherId(),
                            cruce.partida().id(),
                            cruce.partida().identidadHash(),
                            nivel.debil() || cruce.porImporte(),
                            nivel.id(),
                            bankPackId,
                            corridaId,
                            cruce.propuesto());
                })
                .toList());
    }
}
