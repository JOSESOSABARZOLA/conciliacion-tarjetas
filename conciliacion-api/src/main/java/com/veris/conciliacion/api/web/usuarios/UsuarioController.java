package com.veris.conciliacion.api.web.usuarios;

import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Los nombres de los usuarios, para asignar y filtrar (OPA-080; AP-231). La gestión de usuarios (SCR-020) no está. */
@RestController
public class UsuarioController {

    private final UsuarioQueryService usuarios;

    public UsuarioController(UsuarioQueryService usuarios) {
        this.usuarios = usuarios;
    }

    @GetMapping("/api/v1/usuarios/nombres")
    public List<UsuarioNombreResponse> nombres() {
        return usuarios.todosPorNombre().stream()
                .map(usuario -> new UsuarioNombreResponse(usuario.id(), usuario.nombre()))
                .toList();
    }

    /** Esquema {@code UsuarioNombre}. */
    public record UsuarioNombreResponse(long id, String nombre) {}
}
