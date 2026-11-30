package com.veris.conciliacion.core.calendar;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.Objects;

/**
 * El corte provisional de un liquidador semanal: la semana que termina en su día de corte (AP-188; Q-87 y Q-72
 * siguen abiertas). En Diners, de miércoles a martes (DIN-01).
 *
 * @param desde el primer día, incluido
 * @param hasta el día de corte, incluido
 */
public record SemanaDeCorte(LocalDate desde, LocalDate hasta) {

    private static final int DIAS_ANTES_DEL_CIERRE = 6;

    public SemanaDeCorte {
        Objects.requireNonNull(desde, "desde");
        Objects.requireNonNull(hasta, "hasta");
        if (!desde.plusDays(DIAS_ANTES_DEL_CIERRE).equals(hasta)) {
            throw new IllegalArgumentException("Un corte semanal tiene 7 días: " + desde + " a " + hasta);
        }
    }

    /** La semana que contiene la fecha y termina en el día de corte. */
    public static SemanaDeCorte que(LocalDate fecha, DayOfWeek diaDeCorte) {
        LocalDate hasta = fecha.with(TemporalAdjusters.nextOrSame(diaDeCorte));
        return new SemanaDeCorte(hasta.minusDays(DIAS_ANTES_DEL_CIERRE), hasta);
    }

    public boolean contiene(LocalDate fecha) {
        return !fecha.isBefore(desde) && !fecha.isAfter(hasta);
    }
}
