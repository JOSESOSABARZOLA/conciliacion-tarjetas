package com.veris.conciliacion.batch.aplicacion.calculo;

import com.veris.conciliacion.batch.persistencia.calculo.CalculoRepository;
import com.veris.conciliacion.core.canonical.Money;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Consultas de los cálculos de comisión, IVA y retención. Solo lee. */
@Service
public class CalculoQueryService {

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
}
