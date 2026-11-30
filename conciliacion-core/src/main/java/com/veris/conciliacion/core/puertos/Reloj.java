package com.veris.conciliacion.core.puertos;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Puerto del reloj (DEC-008). Los servidores corren en UTC; las fechas de negocio se interpretan en la zona de Ecuador
 * (RNF-041). Sustituible en las pruebas.
 */
public interface Reloj {

    ZoneId ZONA_NEGOCIO = ZoneId.of("America/Guayaquil");

    /** El instante actual. */
    Instant ahora();

    /** La fecha de negocio de hoy, en la zona de Ecuador. */
    default LocalDate hoy() {
        return LocalDate.ofInstant(ahora(), ZONA_NEGOCIO);
    }
}
