package com.veris.conciliacion.batch.aplicacion.calculo;

import com.veris.conciliacion.batch.persistencia.calculo.CalculoRepository;
import com.veris.conciliacion.core.canonical.Money;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Consultas de los cálculos de comisión, IVA y retención. Solo lee. */
@Service
public class CalculoQueryService {

    private static final String COMISION = "COMISION";

    private final CalculoRepository calculos;

    public CalculoQueryService(CalculoRepository calculos) {
        this.calculos = calculos;
    }

    /** El total vigente de cada concepto de una corrida, por concepto. */
    @Transactional(readOnly = true)
    public Map<String, Money> totalesPorConcepto(long corridaId) {
        Map<String, Money> totales = new LinkedHashMap<>();
        calculos.totalesPorConcepto(corridaId).forEach((concepto, total) -> totales.put(concepto, Money.exacto(total)));
        return totales;
    }

    /** La comisión vigente de cada vale que ya la tiene calculada (SCR-006). */
    @Transactional(readOnly = true)
    public Map<Long, Money> comisiones(Collection<Long> transacciones) {
        Map<Long, Money> comisiones = new HashMap<>();
        calculos.vigentesDe(transacciones, COMISION)
                .forEach((transaccion, valor) -> comisiones.put(transaccion, Money.exacto(valor)));
        return comisiones;
    }
}
