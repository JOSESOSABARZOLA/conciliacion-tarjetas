package com.veris.conciliacion.batch.aplicacion.voucher;

import com.veris.conciliacion.batch.persistencia.voucher.LiquidacionRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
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

    /**
     * Una liquidación del corte frente al estado de cuenta: su número, sus 5 dígitos, sus fechas y su estado.
     *
     * @param fechaPagoReal la de la acreditación confirmada (DIN-13)
     * @param fechaPagoDelLiquidador la que declara su archivo en el registro de inicio de su bloque (AP-285)
     */
    public record LiquidacionParaBanco(
            long id,
            long bancoId,
            String numeroLiquidacion,
            String numeroLiquidacion5d,
            LocalDate fechaCorte,
            LocalDate fechaPagoReal,
            LocalDate fechaPagoDelLiquidador,
            String estado) {}

    @Transactional(readOnly = true)
    public List<LiquidacionParaBanco> paraBanco(long corteId) {
        return liquidaciones.paraBanco(corteId).stream()
                .map(fila -> new LiquidacionParaBanco(
                        fila.id(),
                        fila.bancoId(),
                        fila.numeroLiquidacion(),
                        fila.numeroLiquidacion5d(),
                        fila.fechaCorte(),
                        fila.fechaPagoReal(),
                        fila.fechaPagoTeorica(),
                        fila.estado()))
                .toList();
    }

    /** Si alguna liquidación de esos archivos ya está conciliada con el banco o cerrada: el archivo no se anula (AP-321). */
    @Transactional(readOnly = true)
    public boolean algunaConciliadaConBanco(List<Long> archivos) {
        return liquidaciones.algunaConciliadaConBanco(archivos);
    }

    /** El corte de una liquidación. */
    @Transactional(readOnly = true)
    public Optional<Long> corteDe(long liquidacionId) {
        return liquidaciones.corteDe(liquidacionId);
    }
}
