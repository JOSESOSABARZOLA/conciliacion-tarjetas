package com.veris.conciliacion.api.web.sesion;

import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService.UsuarioActivo;
import java.util.List;

/**
 * {@code UsuarioActual} del contrato. {@code bancosPreferidos} va vacío: las preferencias del usuario todavía no se
 * guardan en ninguna tabla.
 */
public record UsuarioActualResponse(
        long id, String nombre, String email, String rol, List<Long> bancosPreferidos, boolean cambiarClave) {

    static UsuarioActualResponse de(UsuarioActivo usuario) {
        return new UsuarioActualResponse(
                usuario.id(), usuario.nombre(), usuario.email(), usuario.rol(), List.of(), usuario.cambiarClave());
    }
}
