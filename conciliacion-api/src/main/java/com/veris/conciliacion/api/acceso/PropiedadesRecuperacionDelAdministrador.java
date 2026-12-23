package com.veris.conciliacion.api.acceso;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Profile;

/**
 * La solicitud de TI para recuperar a un administrador (AP-518): {@code CONCILIACION_ADMIN_RECUPERACION_EMAIL},
 * {@code _CLAVE} y {@code _HASTA}, las tres o ninguna. Se aplica una sola vez y solo hasta {@code hasta}; después se
 * retiran.
 */
@Profile({"staging", "prod"})
@ConfigurationProperties(prefix = "conciliacion.admin.recuperacion")
public record PropiedadesRecuperacionDelAdministrador(String email, String clave, String hasta) {

    /** Si no se dio ninguna de las tres. */
    public boolean vacias() {
        return vacia(email) && vacia(clave) && vacia(hasta);
    }

    /** Si se dieron las tres. */
    public boolean completas() {
        return !vacia(email) && !vacia(clave) && !vacia(hasta);
    }

    private static boolean vacia(String valor) {
        return valor == null || valor.isBlank();
    }

    /** Sin la contraseña ni el correo, para que nunca lleguen a un registro. */
    @Override
    public String toString() {
        return "PropiedadesRecuperacionDelAdministrador[email=" + (vacia(email) ? "" : "(dado)") + ", clave="
                + (vacia(clave) ? "" : "(dada)") + ", hasta=" + (vacia(hasta) ? "" : hasta) + "]";
    }
}
