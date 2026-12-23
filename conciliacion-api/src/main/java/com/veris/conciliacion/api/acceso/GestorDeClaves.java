package com.veris.conciliacion.api.acceso;

import com.veris.conciliacion.api.web.comun.ErrorDeLaApi;
import com.veris.conciliacion.api.web.comun.Problema;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Las contraseñas de las cuentas propias (DEC-075, DEC-076): la política que debe cumplir una nueva y su huella
 * Argon2id. Solo existe en {@code staging} y {@code prod}.
 */
public final class GestorDeClaves {

    /** Tope contra peticiones que harían trabajar de más al cálculo. */
    static final int LONGITUD_MAXIMA = 256;

    private final PasswordEncoder codificador;
    private final PropiedadesAcceso propiedades;

    public GestorDeClaves(PasswordEncoder codificador, PropiedadesAcceso propiedades) {
        this.codificador = codificador;
        this.propiedades = propiedades;
    }

    public int longitudMinima() {
        return propiedades.clave().longitud();
    }

    public int intentos() {
        return propiedades.intentos();
    }

    public Duration bloqueo() {
        return propiedades.bloqueo().duracion();
    }

    /** Lo que impide usar una contraseña nueva, o vacío si cumple la política. */
    public Optional<String> problemaDe(String clave) {
        if (clave == null || clave.isEmpty()) {
            return Optional.of("Escriba la contraseña");
        }
        if (clave.length() < longitudMinima()) {
            return Optional.of("Debe tener al menos " + longitudMinima() + " caracteres");
        }
        if (clave.length() > LONGITUD_MAXIMA) {
            return Optional.of("Debe tener como mucho " + LONGITUD_MAXIMA + " caracteres");
        }
        if (clave.isBlank()) {
            return Optional.of("No puede tener solo espacios");
        }
        return Optional.empty();
    }

    /**
     * La huella de una contraseña nueva que cumple la política.
     *
     * @param campo el campo de la petición, para señalarlo en el error
     * @throws ErrorDeLaApi {@code 400 CLAVE_NO_VALIDA} si no la cumple
     */
    public String huellaDeNueva(String clave, String campo) {
        problemaDe(clave).ifPresent(motivo -> {
            throw new ErrorDeLaApi(
                    400,
                    "CLAVE_NO_VALIDA",
                    "La contraseña no cumple la política",
                    List.of(new Problema.Detalle(campo, motivo)));
        });
        return codificador.encode(clave);
    }

    /** Si la contraseña es la de esa huella; falso si no hay huella. */
    public boolean coincide(String clave, String huella) {
        return clave != null && huella != null && codificador.matches(clave, huella);
    }
}
