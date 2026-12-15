package com.veris.conciliacion.batch.aplicacion.particiones;

import com.veris.conciliacion.batch.persistencia.compartido.ParticionesMensuales;
import com.veris.conciliacion.core.puertos.Reloj;
import java.time.LocalDate;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Al arrancar, crea las particiones del mes en curso y del siguiente de las tablas particionadas por mes (HV-12): así la
 * primera corrida o el primer estado de cuenta del mes no tienen que crearlas mientras otros escriben. Si no se puede,
 * se alerta y la aplicación arranca igual: cada carga crea las que le falten.
 */
@Component
public class ParticionesPorAdelantado implements ApplicationRunner {

    private static final Logger LOG = LoggerFactory.getLogger(ParticionesPorAdelantado.class);

    private final ParticionesMensuales particiones;
    private final Reloj reloj;

    public ParticionesPorAdelantado(ParticionesMensuales particiones, Reloj reloj) {
        this.particiones = particiones;
        this.reloj = reloj;
    }

    @Override
    public void run(ApplicationArguments argumentos) {
        LocalDate mes = reloj.hoy().withDayOfMonth(1);
        List<LocalDate> meses = List.of(mes, mes.plusMonths(1));
        for (ParticionesMensuales.Tabla tabla : ParticionesMensuales.Tabla.values()) {
            try {
                particiones.asegurar(tabla, meses);
            } catch (RuntimeException e) {
                LOG.error("ALERTA: no se crearon por adelantado las particiones de {}", tabla, e);
            }
        }
    }
}
