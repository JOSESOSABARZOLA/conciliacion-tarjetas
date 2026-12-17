package com.veris.conciliacion.batch.aplicacion.cruce;

import com.veris.conciliacion.batch.persistencia.cruce.MatchRepository;
import com.veris.conciliacion.batch.persistencia.cruce.MatchRepository.CruceNuevo;
import com.veris.conciliacion.core.canonical.Money;
import com.veris.conciliacion.core.matching.NivelDeCruce;
import com.veris.conciliacion.core.matching.PartidaCandidata;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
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
     * @param porExcepcion si se propone aunque su nivel concilie solo: era la única candidata con el importe del vale
     *     (AP-266) o su fecha está fuera del margen (AP-402)
     */
    public record CruceDeCorrida(
            long voucherId, PartidaCandidata partida, String nivel, boolean propuesto, boolean porExcepcion) {}

    /**
     * Los cruces de un bloque de la corrida, en su transacción (TRX-04). Cada uno guarda el nivel con que se obtuvo
     * (CA-019-02) y la identidad de la cuenta por cobrar, que ya no podrá cruzarse con otro vale (DEC-006). El de un
     * nivel que pide confirmación queda propuesto; el de un nivel débil nunca nace confirmado (D-3). El que se propone
     * por el importe o por la fecha se guarda débil aunque su nivel no lo sea: así la base exige que lo confirme una
     * persona (AP-266, AP-402).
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
                    if (!cruce.propuesto() && (nivel.requiereConfirmacion() || cruce.porExcepcion())) {
                        throw new IllegalStateException("El cruce del vale " + cruce.voucherId()
                                + " pide confirmación: no puede nacer confirmado");
                    }
                    return new CruceNuevo(
                            cruce.voucherId(),
                            cruce.partida().id(),
                            cruce.partida().identidadHash(),
                            nivel.debil() || cruce.porExcepcion(),
                            nivel.id(),
                            bankPackId,
                            corridaId,
                            cruce.propuesto());
                })
                .toList());
    }

    /** La regla del cruce de una diferencia aceptada que lleva al ERP el importe del vale (AP-367). */
    public static final String REGLA_DIFERENCIA_IMPORTE_DEL_VALE = "aceptar-diferencia-importe-vale";

    /** La regla del cruce de una diferencia aceptada que lleva al ERP el importe de la cuenta por cobrar (AP-367). */
    public static final String REGLA_DIFERENCIA_IMPORTE_DE_AX = "aceptar-diferencia-importe-cxc";

    /**
     * Cruza un vale con la cuenta por cobrar de otro importe, a mano y confirmado por quien acepta la diferencia (AP-367),
     * en la transacción de quien lo pide. La regla dice qué importe va al ERP.
     *
     * @param diferencia el vale menos la cuenta por cobrar
     * @param importeDeAx si al ERP va el importe de la cuenta por cobrar; si no, el del vale
     * @return el id del cruce
     * @throws org.springframework.dao.DuplicateKeyException si la cuenta por cobrar ya está cruzada con otro vale (RB-33)
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public long aceptarConDiferencia(
            long valeId,
            LineaACruzar linea,
            Money diferencia,
            boolean importeDeAx,
            long bankPackId,
            long usuarioId,
            OffsetDateTime ahora) {
        return matches.insertarManual(
                valeId,
                linea.partidaErpId(),
                linea.identidadHash(),
                importeDeAx ? REGLA_DIFERENCIA_IMPORTE_DE_AX : REGLA_DIFERENCIA_IMPORTE_DEL_VALE,
                bankPackId,
                usuarioId,
                ahora,
                false,
                diferencia.valor());
    }

    /** La regla con que se registran los cruces de una partida en varias líneas (AP-364). */
    public static final String REGLA_VARIAS_LINEAS = "partida-en-varias-lineas";

    /** Una línea de AX que se cruza con el vale. */
    public record LineaACruzar(long partidaErpId, String identidadHash) {}

    /**
     * Cruza un vale con las varias líneas en que AX registró su cobro, a mano y confirmado por quien lo decide (AP-364;
     * V010), en la transacción de quien lo pide.
     *
     * @return el id de cada cruce, en el orden de las líneas
     * @throws org.springframework.dao.DuplicateKeyException si una línea ya está cruzada con otro vale (RB-33)
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<Long> cruzarVariasLineas(
            long valeId, List<LineaACruzar> lineas, long bankPackId, long usuarioId, OffsetDateTime ahora) {
        if (lineas.size() < 2) {
            throw new IllegalArgumentException("Una partida en varias líneas tiene al menos dos");
        }
        return lineas.stream()
                .map(linea -> matches.insertarManual(
                        valeId,
                        linea.partidaErpId(),
                        linea.identidadHash(),
                        REGLA_VARIAS_LINEAS,
                        bankPackId,
                        usuarioId,
                        ahora,
                        true))
                .toList();
    }
}
