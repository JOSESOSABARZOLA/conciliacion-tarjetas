package com.veris.conciliacion.api.web.sesion;

import com.veris.conciliacion.api.acceso.GestorDeClaves;
import com.veris.conciliacion.api.web.comun.ErrorDeLaApi;
import com.veris.conciliacion.api.web.comun.Problema;
import com.veris.conciliacion.api.web.comun.UsuarioAutenticado;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService.CuentaDeAcceso;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService.UsuarioActivo;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioService;
import com.veris.conciliacion.core.puertos.Reloj;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * El acceso con contraseña de las cuentas propias provisionales (OPA-001 y OPA-094; DEC-075, DEC-076). Solo en
 * {@code staging} y {@code prod}; en {@code local} entra el acceso de prueba de {@link SesionController}.
 *
 * <p>Un correo que no existe y una contraseña equivocada responden lo mismo. Cada fallo de una cuenta existente suma un
 * intento; al llegar al máximo, la cuenta queda bloqueada el tiempo de la política (AP-516).
 */
@RestController
@Profile({"staging", "prod"})
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@RequestMapping("/api/v1/auth")
public class AccesoController {

    private static final Logger LOG = LoggerFactory.getLogger(AccesoController.class);
    private static final String CREDENCIALES_NO_VALIDAS = "CREDENCIALES_NO_VALIDAS";

    private final AuthenticationManager autenticador;
    private final GestorDeClaves claves;
    private final UsuarioQueryService consultas;
    private final UsuarioService usuarios;
    private final AperturaDeSesion apertura;
    private final Reloj reloj;

    public AccesoController(
            AuthenticationManager autenticador,
            GestorDeClaves claves,
            UsuarioQueryService consultas,
            UsuarioService usuarios,
            AperturaDeSesion apertura,
            Reloj reloj) {
        this.autenticador = autenticador;
        this.claves = claves;
        this.consultas = consultas;
        this.usuarios = usuarios;
        this.apertura = apertura;
        this.reloj = reloj;
    }

    @PostMapping("/login")
    public UsuarioActualResponse iniciar(
            @Valid @RequestBody SesionIniciarRequest cuerpo,
            HttpServletRequest peticion,
            HttpServletResponse respuesta) {
        if (cuerpo.password() == null || cuerpo.password().isEmpty()) {
            throw ErrorDeLaApi.campoNoValido("password", "Escriba su contraseña");
        }
        Optional<CuentaDeAcceso> cuenta = consultas.cuentaParaAcceso(cuerpo.email());
        try {
            autenticador.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(cuerpo.email(), cuerpo.password()));
        } catch (LockedException bloqueada) {
            throw bloqueada(cuenta.map(CuentaDeAcceso::bloqueadoHasta).orElse(null));
        } catch (AuthenticationException fallo) {
            if (cuenta.isPresent()) {
                Optional<Instant> hasta =
                        usuarios.registrarFallo(cuenta.get().id(), claves.intentos(), claves.bloqueo());
                if (hasta.isPresent()) {
                    LOG.warn(
                            "Cuenta {} bloqueada por intentos fallidos",
                            cuenta.get().id());
                    throw bloqueada(hasta.get());
                }
            }
            // El identificador si la cuenta existe; nunca el correo escrito ni la contraseña (RLG-08; SEC-101)
            LOG.warn(
                    "Inicio de sesión fallido (RLG-08){}",
                    cuenta.map(c -> ": cuenta " + c.id()).orElse(": el correo no corresponde a ninguna cuenta"));
            throw new ErrorDeLaApi(401, CREDENCIALES_NO_VALIDAS, "El correo o la contraseña no son correctos");
        }
        long id = cuenta.orElseThrow().id();
        usuarios.registrarAcceso(id);
        UsuarioActivo usuario = consultas
                .activo(id)
                .orElseThrow(() ->
                        new ErrorDeLaApi(401, CREDENCIALES_NO_VALIDAS, "El correo o la contraseña no son correctos"));
        apertura.abrir(UsuarioAutenticado.de(usuario), peticion, respuesta);
        LOG.info("Sesión abierta por el usuario {} (RLG-08)", id);
        return UsuarioActualResponse.de(usuario);
    }

    /** Cambiar la propia contraseña (OPA-094): pide la actual, y la nueva cumple la política y es distinta. */
    @PostMapping("/clave")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cambiarClave(
            @AuthenticationPrincipal UsuarioAutenticado usuario,
            @Valid @RequestBody CambioDeClaveRequest cuerpo,
            HttpServletRequest peticion,
            HttpServletResponse respuesta) {
        String huellaActual = consultas.claveDe(usuario.id()).orElse(null);
        if (!claves.coincide(cuerpo.claveActual(), huellaActual)) {
            usuarios.registrarFallo(usuario.id(), claves.intentos(), claves.bloqueo());
            throw new ErrorDeLaApi(401, CREDENCIALES_NO_VALIDAS, "La contraseña actual no es correcta");
        }
        if (cuerpo.claveNueva().equals(cuerpo.claveActual())) {
            throw new ErrorDeLaApi(
                    400,
                    "CLAVE_NO_VALIDA",
                    "La contraseña no cumple la política",
                    List.of(new Problema.Detalle("claveNueva", "Debe ser distinta de la actual")));
        }
        usuarios.cambiarClavePropia(usuario.id(), claves.huellaDeNueva(cuerpo.claveNueva(), "claveNueva"));
        apertura.actualizar(
                new UsuarioAutenticado(usuario.id(), usuario.nombre(), usuario.rol(), false), peticion, respuesta);
        LOG.info("El usuario {} cambió su contraseña", usuario.id());
    }

    private ErrorDeLaApi bloqueada(Instant hasta) {
        long minutos = hasta == null
                ? claves.bloqueo().toMinutes()
                : Math.max(1, (Duration.between(reloj.ahora(), hasta).toSeconds() + 59) / 60);
        return new ErrorDeLaApi(
                401,
                "CUENTA_BLOQUEADA",
                "La cuenta está bloqueada por intentos fallidos. Inténtelo de nuevo en " + minutos
                        + (minutos == 1 ? " minuto" : " minutos")
                        + " o pida al administrador una contraseña temporal");
    }
}
