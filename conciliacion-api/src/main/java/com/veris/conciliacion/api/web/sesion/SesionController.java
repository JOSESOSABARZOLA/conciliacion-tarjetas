package com.veris.conciliacion.api.web.sesion;

import com.veris.conciliacion.api.web.comun.ErrorDeLaApi;
import com.veris.conciliacion.api.web.comun.UsuarioAutenticado;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService.UsuarioActivo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * El acceso de prueba (OPA-001; AP-192, opción A): solo existe con el perfil {@code local} y con datos sintéticos
 * (DEC-020, SEC-012). Abre la sesión del usuario activo con ese correo, sin contraseña, e ignora la que llegue. En
 * {@code staging} y {@code prod} la misma ruta la atiende {@link AccesoController}, con contraseña (DEC-075).
 */
@RestController
@Profile("local")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@RequestMapping("/api/v1/auth")
public class SesionController {

    private static final Logger LOG = LoggerFactory.getLogger(SesionController.class);

    private final UsuarioQueryService usuarios;
    private final AperturaDeSesion apertura;

    public SesionController(UsuarioQueryService usuarios, AperturaDeSesion apertura) {
        this.usuarios = usuarios;
        this.apertura = apertura;
    }

    @PostMapping("/login")
    public UsuarioActualResponse iniciar(
            @Valid @RequestBody SesionIniciarRequest cuerpo,
            HttpServletRequest peticion,
            HttpServletResponse respuesta) {
        UsuarioActivo usuario = usuarios.paraIniciarSesion(cuerpo.email()).orElseThrow(() -> {
            // Nunca el correo escrito (RLG-08; SEC-101): no hay usuario del que dar el identificador
            LOG.warn("Inicio de sesión de prueba fallido (RLG-08): el correo no corresponde a ningún usuario activo");
            return new ErrorDeLaApi(401, "CREDENCIALES_NO_VALIDAS", "El correo no corresponde a ningún usuario activo");
        });
        apertura.abrir(UsuarioAutenticado.de(usuario), peticion, respuesta);
        LOG.info("Sesión de prueba abierta por el usuario {} (RLG-08)", usuario.id());
        return UsuarioActualResponse.de(usuario);
    }
}
