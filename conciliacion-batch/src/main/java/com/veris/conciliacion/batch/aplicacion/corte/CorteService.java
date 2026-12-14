package com.veris.conciliacion.batch.aplicacion.corte;

import com.veris.conciliacion.batch.persistencia.corte.CorteRepository;
import com.veris.conciliacion.batch.persistencia.corte.CorteRepository.CorteConCorridas;
import com.veris.conciliacion.core.calendar.SemanaDeCorte;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * El dueño de {@code cortes} (CMP-CTL; BACKEND_COMPONENT_DESIGN §3.3). Un corte es un periodo de una o varias semanas
 * completas del banco, y dos cortes del mismo banco no se cruzan (AP-369; DEC-069).
 */
@Service
public class CorteService {

    private static final String ABIERTO = "ABIERTO";
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd-MM-yyyy");

    private final CorteRepository cortes;

    public CorteService(CorteRepository cortes) {
        this.cortes = cortes;
    }

    /**
     * El corte que recibe una liquidación, y los cortes que absorbió para recibirla: sus archivos pasan a ese corte.
     */
    public record Asignacion(long corteId, List<Long> absorbidos) {}

    /** No se puede asignar el corte sin mezclar la liquidación con lo que ya se concilió o se cerró (AP-369, D3). */
    public static final class CorteNoAmpliable extends RuntimeException {

        private static final long serialVersionUID = 1L;

        CorteNoAmpliable(String motivo) {
            super(motivo);
        }
    }

    /**
     * El corte de esa semana para el banco, creado si todavía no existe, en la transacción de quien lo pide: el que ya
     * la contiene, aunque sea de varias semanas, o uno nuevo de esa semana. La semana es la de la fecha de vale más
     * reciente, regla provisional (AP-188; Q-87 y Q-72 siguen abiertas).
     */
    @Transactional
    public long asegurarCorte(long bancoId, SemanaDeCorte semana) {
        return asignar(bancoId, semana, false, Optional.empty()).corteId();
    }

    /**
     * El corte de una liquidación, en la transacción de quien lo pide (AP-369; DEC-069).
     *
     * <p>Sin proceso, el de su semana, como {@link #asegurarCorte}. En un proceso de carga, todas sus liquidaciones van
     * a un solo corte, que se amplía para cubrir de la primera a la última semana (D2). Si al ampliarlo se cruza con otro
     * corte abierto y sin corridas, lo absorbe; si ese otro ya tiene corridas o no está abierto, no se amplía (D3).
     *
     * @param enProceso si la liquidación llegó en un proceso de carga
     * @param delProceso el corte que ya tienen otras liquidaciones del proceso, si alguna lo tiene
     * @throws CorteNoAmpliable si habría que mezclarla con un corte que ya tiene corridas o no está abierto; se lanza
     *     antes de cambiar nada y no deshace la transacción de quien lo pide, que rechaza la liquidación
     */
    @Transactional(noRollbackFor = CorteNoAmpliable.class)
    public Asignacion asignar(long bancoId, SemanaDeCorte semana, boolean enProceso, Optional<Long> delProceso) {
        cortes.bloquearBanco(bancoId);
        Optional<CorteConCorridas> queLaContiene = cortes.queContiene(bancoId, semana.desde());
        if (!enProceso) {
            return new Asignacion(
                    queLaContiene.map(CorteConCorridas::id).orElseGet(() -> crear(bancoId, semana)), List.of());
        }
        CorteConCorridas base;
        if (delProceso.isPresent()) {
            base = cortes.conCorridas(delProceso.get())
                    .orElseThrow(() -> new IllegalStateException("No existe el corte " + delProceso.get()));
        } else if (queLaContiene.isPresent()) {
            base = queLaContiene.get();
            comprobarQueSeMezcla(base);
        } else {
            base = cortes.conCorridas(crear(bancoId, semana)).orElseThrow();
        }
        LocalDate desde = menor(base.fechaDesde(), semana.desde());
        LocalDate hasta = mayor(base.fechaHasta(), semana.hasta());
        List<Long> absorbidos = new ArrayList<>();
        List<CorteConCorridas> cruzados = cortes.queSeCruzan(bancoId, desde, hasta, base.id());
        while (!cruzados.isEmpty()) {
            for (CorteConCorridas cruzado : cruzados) {
                comprobarQueSeMezcla(cruzado);
                absorbidos.add(cruzado.id());
                desde = menor(desde, cruzado.fechaDesde());
                hasta = mayor(hasta, cruzado.fechaHasta());
            }
            // Lo absorbido puede ir más allá del periodo: se vuelve a mirar con el periodo ampliado
            List<Long> vistos = List.copyOf(absorbidos);
            cruzados = cortes.queSeCruzan(bancoId, desde, hasta, base.id()).stream()
                    .filter(otro -> !vistos.contains(otro.id()))
                    .toList();
        }
        boolean cambia = !desde.equals(base.fechaDesde()) || !hasta.equals(base.fechaHasta());
        if (cambia) {
            comprobarQueSeMezcla(base);
        }
        for (long absorbido : absorbidos) {
            if (cortes.borrarAbsorbido(absorbido) != 1) {
                throw new IllegalStateException("El corte " + absorbido + " cambió mientras se absorbía");
            }
        }
        if (cambia) {
            cortes.cambiarPeriodo(base.id(), desde, hasta);
        }
        return new Asignacion(base.id(), List.copyOf(absorbidos));
    }

    private long crear(long bancoId, SemanaDeCorte semana) {
        cortes.crearSiNoExiste(bancoId, semana.desde(), semana.hasta());
        return cortes.porInicio(bancoId, semana.desde()).orElseThrow().id();
    }

    /** Un corte con el que se puede juntar lo nuevo: abierto y sin corridas (D3). */
    private static void comprobarQueSeMezcla(CorteConCorridas corte) {
        String periodo = "el corte del " + FECHA.format(corte.fechaDesde()) + " al " + FECHA.format(corte.fechaHasta());
        if (!ABIERTO.equals(corte.estado())) {
            throw new CorteNoAmpliable("El periodo del proceso de carga se cruza con " + periodo + ", que está "
                    + corte.estado() + ": lo cerrado no se mezcla (AP-369)");
        }
        if (corte.conCorridas()) {
            throw new CorteNoAmpliable("El periodo del proceso de carga se cruza con " + periodo
                    + ", que ya tiene corridas: lo ya procesado no se mezcla. Cargue ese archivo solo, sin juntarlo con"
                    + " otros, o junte solo semanas sin corridas (AP-369)");
        }
    }

    private static LocalDate menor(LocalDate una, LocalDate otra) {
        return una.isBefore(otra) ? una : otra;
    }

    private static LocalDate mayor(LocalDate una, LocalDate otra) {
        return una.isAfter(otra) ? una : otra;
    }
}
