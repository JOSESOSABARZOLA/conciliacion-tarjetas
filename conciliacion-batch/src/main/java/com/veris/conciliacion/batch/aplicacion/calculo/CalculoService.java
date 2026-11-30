package com.veris.conciliacion.batch.aplicacion.calculo;

import com.veris.conciliacion.batch.persistencia.calculo.CalculoRepository;
import com.veris.conciliacion.batch.persistencia.calculo.CalculoRepository.CalculoNuevo;
import com.veris.conciliacion.core.calculation.CalculoDelVoucher;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** El dueño de {@code calculos} (CMP-CAL). */
@Service
public class CalculoService {

    /** La regla de los cálculos que trae el archivo del liquidador, sin tasa (AP-191, decisión 5). */
    public static final String REGLA_DEL_ARCHIVO = "viene_en_archivo";

    private final CalculoRepository calculos;

    public CalculoService(CalculoRepository calculos) {
        this.calculos = calculos;
    }

    /** Los cálculos de un vale de la corrida, con su liquidación. */
    public record CalculosDeCorrida(long voucherId, Long liquidacionId, List<CalculoDelVoucher> calculos) {}

    /** Los cálculos de un bloque de la corrida, vigentes, en su transacción (TRX-04). */
    @Transactional
    public void registrar(long corridaId, long bankPackId, List<CalculosDeCorrida> bloque) {
        List<CalculoNuevo> nuevos = new ArrayList<>();
        for (CalculosDeCorrida delVoucher : bloque) {
            for (CalculoDelVoucher calculo : delVoucher.calculos()) {
                nuevos.add(new CalculoNuevo(
                        delVoucher.voucherId(),
                        delVoucher.liquidacionId(),
                        calculo.concepto().name(),
                        calculo.base().valor(),
                        calculo.valor().valor(),
                        bankPackId,
                        corridaId,
                        REGLA_DEL_ARCHIVO));
            }
        }
        calculos.insertar(nuevos);
    }
}
