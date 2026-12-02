package com.veris.conciliacion.batch.aplicacion.voucher;

import com.veris.conciliacion.batch.persistencia.voucher.LiquidacionRepository;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Consultas de las liquidaciones de los liquidadores. Solo lee. */
@Service
public class LiquidacionQueryService {

    private final LiquidacionRepository liquidaciones;

    public LiquidacionQueryService(LiquidacionRepository liquidaciones) {
        this.liquidaciones = liquidaciones;
    }

    public record LiquidacionDelCorte(String numeroLiquidacion, LocalDate fechaCorte) {}

    /** Las liquidaciones de un corte, por fecha de corte y número. */
    @Transactional(readOnly = true)
    public List<LiquidacionDelCorte> delCorte(long corteId) {
        return liquidaciones.delCorte(corteId).stream()
                .map(fila -> new LiquidacionDelCorte(fila.numeroLiquidacion(), fila.fechaCorte()))
                .toList();
    }
}
