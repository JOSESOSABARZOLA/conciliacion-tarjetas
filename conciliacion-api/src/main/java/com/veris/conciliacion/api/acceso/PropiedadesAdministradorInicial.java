package com.veris.conciliacion.api.acceso;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Profile;

/**
 * El primer administrador, que da TI al instalar (DEC-075 §2.2): {@code CONCILIACION_ADMIN_INICIAL_EMAIL},
 * {@code _NOMBRE} y {@code _CLAVE}, las tres o ninguna. Solo se usan si no hay ningún administrador activo; después se
 * retiran.
 */
@Profile({"staging", "prod"})
@ConfigurationProperties(prefix = "conciliacion.admin.inicial")
public record PropiedadesAdministradorInicial(String email, String nombre, String clave) {

    /** Si no se dio ninguna de las tres. */
    public boolean vacias() {
        return vacia(email) && vacia(nombre) && vacia(clave);
    }

    /** Si se dieron las tres. */
    public boolean completas() {
        return !vacia(email) && !vacia(nombre) && !vacia(clave);
    }

    private static boolean vacia(String valor) {
        return valor == null || valor.isBlank();
    }

    /** Sin la contraseña, para que nunca llegue a un registro. */
    @Override
    public String toString() {
        return "PropiedadesAdministradorInicial[email=" + (vacia(email) ? "" : "(dado)") + ", nombre="
                + (vacia(nombre) ? "" : "(dado)") + ", clave=" + (vacia(clave) ? "" : "(dada)") + "]";
    }
}
