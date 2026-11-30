package com.veris.conciliacion.api.web.sesion;

import com.veris.conciliacion.api.web.comun.ErrorDeLaApi;
import com.veris.conciliacion.api.web.comun.UsuarioAutenticado;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** El usuario de la sesión y su rol (OPA-002). */
@RestController
public class UsuarioActualController {

    private final UsuarioQueryService usuarios;

    public UsuarioActualController(UsuarioQueryService usuarios) {
        this.usuarios = usuarios;
    }

    @GetMapping("/api/v1/me")
    public UsuarioActualResponse actual(@AuthenticationPrincipal UsuarioAutenticado usuario) {
        return usuarios.activo(usuario.id())
                .map(UsuarioActualResponse::de)
                .orElseThrow(
                        () -> new ErrorDeLaApi(401, "SESION_REQUERIDA", "El usuario de la sesión ya no está activo"));
    }
}
