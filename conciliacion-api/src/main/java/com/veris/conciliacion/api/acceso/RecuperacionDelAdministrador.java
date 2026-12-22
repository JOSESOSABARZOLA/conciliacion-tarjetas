package com.veris.conciliacion.api.acceso;

import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioNoEncontrado;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioService;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioService.Recuperacion;
import com.veris.conciliacion.core.puertos.Reloj;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;

/**
 * Recupera a un administrador al arrancar, con la solicitud que da TI (AP-518), cuando nadie puede darle una contraseña
 * temporal desde el panel. La solicitud vale hasta {@code hasta}, como mucho 24 horas, y se aplica una sola vez: un
 * reinicio con las mismas variables no vuelve a cambiar la contraseña. Una solicitud incorrecta impide el arranque;
 * una aplicada o vencida solo avisa. Ni la contraseña ni el correo llegan al registro.
 */
public final class RecuperacionDelAdministrador implements ApplicationRunner, Ordered {

    /** Lo más lejos que puede quedar {@code hasta}: una solicitud no se deja abierta. */
    static final Duration VIGENCIA_MAXIMA = Duration.ofHours(24);

    private static final Logger LOG = LoggerFactory.getLogger(RecuperacionDelAdministrador.class);

    private final PropiedadesRecuperacionDelAdministrador propiedades;
    private final GestorDeClaves claves;
    private final UsuarioService usuarios;
    private final Reloj reloj;

    public RecuperacionDelAdministrador(
            PropiedadesRecuperacionDelAdministrador propiedades,
            GestorDeClaves claves,
            UsuarioService usuarios,
            Reloj reloj) {
        this.propiedades = propiedades;
        this.claves = claves;
        this.usuarios = usuarios;
        this.reloj = reloj;
    }

    /** Antes que el primer administrador, que avisa si no hay ninguno activo. */
    @Override
    public int getOrder() {
        return 0;
    }

    @Override
    public void run(ApplicationArguments argumentos) {
        if (propiedades.vacias()) {
            return;
        }
        if (!propiedades.completas()) {
            throw new IllegalStateException("CONCILIACION_ADMIN_RECUPERACION_EMAIL, _CLAVE y _HASTA van las tres"
                    + " juntas, o ninguna (AP-518)");
        }
        Instant hasta = hasta();
        Instant ahora = reloj.ahora();
        if (hasta.isAfter(ahora.plus(VIGENCIA_MAXIMA))) {
            throw new IllegalStateException(
                    "CONCILIACION_ADMIN_RECUPERACION_HASTA no puede quedar a más de 24 horas del arranque");
        }
        if (!propiedades.email().contains("@")) {
            throw new IllegalStateException("CONCILIACION_ADMIN_RECUPERACION_EMAIL no es un correo");
        }
        claves.problemaDe(propiedades.clave()).ifPresent(motivo -> {
            throw new IllegalStateException("CONCILIACION_ADMIN_RECUPERACION_CLAVE no cumple la política: " + motivo);
        });
        if (!hasta.isAfter(ahora)) {
            LOG.warn("La solicitud de recuperación del administrador venció: no se aplica. Retire"
                    + " CONCILIACION_ADMIN_RECUPERACION_*");
            return;
        }
        Recuperacion resultado;
        try {
            resultado = usuarios.recuperarAdministrador(
                    propiedades.email(),
                    claves.huellaDeNueva(propiedades.clave(), "clave"),
                    propiedades.hasta().strip());
        } catch (UsuarioNoEncontrado error) {
            throw new IllegalStateException("CONCILIACION_ADMIN_RECUPERACION_EMAIL no es de un administrador", error);
        }
        if (resultado.aplicada()) {
            LOG.info(
                    "Administrador recuperado (usuario {}): debe cambiar su contraseña al entrar. Retire"
                            + " CONCILIACION_ADMIN_RECUPERACION_*",
                    resultado.usuarioId());
        } else {
            LOG.warn(
                    "La solicitud de recuperación del administrador (usuario {}) ya se aplicó: no se repite. Retire"
                            + " CONCILIACION_ADMIN_RECUPERACION_*",
                    resultado.usuarioId());
        }
    }

    private Instant hasta() {
        try {
            return OffsetDateTime.parse(propiedades.hasta().strip()).toInstant();
        } catch (DateTimeParseException error) {
            throw new IllegalStateException(
                    "CONCILIACION_ADMIN_RECUPERACION_HASTA debe ser una fecha y hora con su"
                            + " zona, por ejemplo 2026-12-23T18:00-05:00",
                    error);
        }
    }
}
