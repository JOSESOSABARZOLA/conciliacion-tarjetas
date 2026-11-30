package com.veris.conciliacion.batch.aplicacion.corte;

import com.veris.conciliacion.batch.persistencia.corte.CorteRepository;
import com.veris.conciliacion.batch.persistencia.corte.CorteRepository.CorteFila;
import com.veris.conciliacion.core.calendar.SemanaDeCorte;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** El dueño de {@code cortes} (CMP-CTL; BACKEND_COMPONENT_DESIGN §3.3). */
@Service
public class CorteService {

    private final CorteRepository cortes;

    public CorteService(CorteRepository cortes) {
        this.cortes = cortes;
    }

    /**
     * El corte de esa semana para el banco, creado si todavía no existe, en la transacción de quien lo pide. La regla
     * es provisional: la semana de la fecha de vale más reciente (AP-188; Q-87 y Q-72 siguen abiertas).
     *
     * @throws IllegalStateException si ya hay un corte que empieza ese día con otro fin
     */
    @Transactional
    public long asegurarCorte(long bancoId, SemanaDeCorte semana) {
        cortes.crearSiNoExiste(bancoId, semana.desde(), semana.hasta());
        CorteFila corte = cortes.porInicio(bancoId, semana.desde()).orElseThrow();
        if (!corte.fechaHasta().equals(semana.hasta())) {
            throw new IllegalStateException("El corte " + corte.id() + " empieza el " + semana.desde()
                    + " pero termina el " + corte.fechaHasta() + ", no el " + semana.hasta());
        }
        return corte.id();
    }
}
