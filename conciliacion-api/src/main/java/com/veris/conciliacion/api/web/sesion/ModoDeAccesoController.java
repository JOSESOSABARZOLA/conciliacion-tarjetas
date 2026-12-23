package com.veris.conciliacion.api.web.sesion;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.veris.conciliacion.api.acceso.GestorDeClaves;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Qué pide el panel para entrar (OPA-093; DEC-075): {@code PRUEBA} con el perfil {@code local}, solo el correo, y
 * {@code CONTRASENA} en {@code staging} y {@code prod}, con la longitud mínima de una contraseña nueva. Es pública.
 */
@RestController
public class ModoDeAccesoController {

    private final ObjectProvider<GestorDeClaves> claves;

    public ModoDeAccesoController(ObjectProvider<GestorDeClaves> claves) {
        this.claves = claves;
    }

    /** Esquema {@code ModoDeAcceso}: sin {@code claveLongitudMinima} en el modo de prueba. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ModoDeAccesoResponse(String modo, Integer claveLongitudMinima) {}

    @GetMapping("/api/v1/auth/modo")
    public ModoDeAccesoResponse modo() {
        GestorDeClaves gestor = claves.getIfAvailable();
        return gestor == null
                ? new ModoDeAccesoResponse("PRUEBA", null)
                : new ModoDeAccesoResponse("CONTRASENA", gestor.longitudMinima());
    }
}
