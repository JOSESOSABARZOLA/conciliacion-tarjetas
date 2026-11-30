package com.veris.conciliacion.batch.configuracion;

import com.veris.conciliacion.core.puertos.Reloj;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Component;

/** El reloj del sistema en UTC; la fecha de negocio la da el puerto en la zona de Ecuador (RNF-041). */
@Component
public class RelojSistema implements Reloj {

    private final Clock reloj;

    public RelojSistema() {
        this(Clock.systemUTC());
    }

    RelojSistema(Clock reloj) {
        this.reloj = reloj;
    }

    @Override
    public Instant ahora() {
        return reloj.instant();
    }
}
