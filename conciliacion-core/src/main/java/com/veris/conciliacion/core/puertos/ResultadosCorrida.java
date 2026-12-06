package com.veris.conciliacion.core.puertos;

import com.veris.conciliacion.core.calculation.CalculoDelVoucher;
import com.veris.conciliacion.core.matching.ErrorDelVoucher;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.Conciliado;
import com.veris.conciliacion.core.matching.ResultadoDeCruce.Propuesto;
import java.util.List;

/**
 * Persiste los resultados de un bloque de la corrida: cruces, errores y cálculos (COMPONENT_CATALOG §6.2). Su
 * implementación reparte el bloque entre los servicios dueños de cada tabla, en la transacción del bloque, y no escribe
 * nada por su cuenta (DEC-057). Cada operación se puede repetir sin duplicar nada: un paso que falla se reanuda.
 */
public interface ResultadosCorrida {

    /** Los cálculos de un vale. */
    record CalculosDeUnVoucher(long voucherId, List<CalculoDelVoucher> calculos) {

        public CalculosDeUnVoucher {
            calculos = List.copyOf(calculos);
        }
    }

    /** Los vales que rechazó el liquidador pasan a rechazados, antes del cruce (DEC-008 §2.4). */
    void apartarRechazos(long corridaId, List<Long> vouchers);

    /** Los cruces del bloque que concilian solos, y sus vales, conciliados. */
    void conciliar(long corridaId, List<Conciliado> bloque);

    /** Los cruces del bloque que piden confirmación: quedan propuestos y sus vales esperan a una persona (RB-26). */
    void proponer(long corridaId, List<Propuesto> bloque);

    void registrarCalculos(long corridaId, List<CalculosDeUnVoucher> bloque);

    /** Lo no cruzado del bloque, con su motivo; sus vales quedan sin cuadrar, salvo los rechazados. */
    void registrarErrores(long corridaId, List<ErrorDelVoucher> bloque);

    /** En un reproceso (RF-044): los cruces del bloque resuelven los errores de sus vales, que quedan conciliados. */
    void conciliarErrores(long corridaId, List<Conciliado> bloque);

    /** En un reproceso: los cruces propuestos del bloque resuelven los errores de sus vales, que esperan a una persona. */
    void proponerErrores(long corridaId, List<Propuesto> bloque);

    /** En un reproceso: lo que siguió sin cruzar vuelve a la bandeja con su motivo de ahora y un intento más. */
    void reabrirErrores(long corridaId, List<ErrorDelVoucher> bloque);
}
