package com.veris.conciliacion.api.web.usuarios;

import com.veris.conciliacion.api.acceso.GestorDeClaves;
import com.veris.conciliacion.api.web.comun.ErrorDeLaApi;
import com.veris.conciliacion.api.web.comun.Problema;
import com.veris.conciliacion.api.web.comun.UsuarioAutenticado;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioNoEncontrado;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService.UsuarioAdministrado;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioService;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioService.CambioDeUsuario;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioService.NuevoUsuario;
import com.veris.conciliacion.core.puertos.Reloj;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Los usuarios: sus nombres para asignar y filtrar (OPA-080; AP-231), para todos, y su gestión (OPA-070 a OPA-072;
 * SCR-020; DEC-075), solo para el administrador. En {@code staging} y {@code prod} el alta lleva una contraseña temporal;
 * en {@code local} no hay contraseñas y {@code claveTemporal} se ignora.
 */
@RestController
public class UsuarioController {

    private static final String ROLES = "ANALISTA|CONTADORA|AUDITOR|ADMIN";

    private final UsuarioQueryService consultas;
    private final UsuarioService usuarios;
    private final ObjectProvider<GestorDeClaves> claves;
    private final Reloj reloj;

    public UsuarioController(
            UsuarioQueryService consultas,
            UsuarioService usuarios,
            ObjectProvider<GestorDeClaves> claves,
            Reloj reloj) {
        this.consultas = consultas;
        this.usuarios = usuarios;
        this.claves = claves;
        this.reloj = reloj;
    }

    @GetMapping("/api/v1/usuarios/nombres")
    public List<UsuarioNombreResponse> nombres() {
        return consultas.todosPorNombre().stream()
                .map(usuario -> new UsuarioNombreResponse(usuario.id(), usuario.nombre()))
                .toList();
    }

    /** Esquema {@code UsuarioNombre}. */
    public record UsuarioNombreResponse(long id, String nombre) {}

    @GetMapping("/api/v1/usuarios")
    public List<UsuarioResponse> lista() {
        Instant ahora = reloj.ahora();
        return consultas.administrables().stream()
                .map(usuario -> UsuarioResponse.de(usuario, ahora))
                .toList();
    }

    @PostMapping("/api/v1/usuarios")
    @ResponseStatus(HttpStatus.CREATED)
    public UsuarioResponse crear(
            @Valid @RequestBody UsuarioNuevoRequest cuerpo, @AuthenticationPrincipal UsuarioAutenticado admin) {
        GestorDeClaves gestor = claves.getIfAvailable();
        String huella = null;
        if (gestor != null) {
            if (cuerpo.claveTemporal() == null) {
                throw new ErrorDeLaApi(
                        400,
                        "CLAVE_NO_VALIDA",
                        "Falta la contraseña temporal",
                        List.of(new Problema.Detalle("claveTemporal", "Escriba una contraseña temporal")));
            }
            huella = gestor.huellaDeNueva(cuerpo.claveTemporal(), "claveTemporal");
        }
        UsuarioAdministrado creado = usuarios.crear(
                new NuevoUsuario(cuerpo.email(), cuerpo.nombre(), cuerpo.rol(), cuerpo.activo(), huella), admin.id());
        return UsuarioResponse.de(creado, reloj.ahora());
    }

    @PatchMapping("/api/v1/usuarios/{id}")
    public UsuarioResponse modificar(
            @PathVariable long id,
            @Valid @RequestBody UsuarioCambioRequest cuerpo,
            @AuthenticationPrincipal UsuarioAutenticado admin) {
        GestorDeClaves gestor = claves.getIfAvailable();
        String huella = gestor == null || cuerpo.claveTemporal() == null
                ? null
                : gestor.huellaDeNueva(cuerpo.claveTemporal(), "claveTemporal");
        if (consultas.administrable(id).isEmpty()) {
            throw new UsuarioNoEncontrado("El usuario " + id + " no existe");
        }
        UsuarioAdministrado cambiado = usuarios.modificar(
                id,
                new CambioDeUsuario(cuerpo.email(), cuerpo.nombre(), cuerpo.rol(), cuerpo.activo(), huella),
                admin.id());
        return UsuarioResponse.de(cambiado, reloj.ahora());
    }

    /** Esquema {@code Usuario}: sin la contraseña ni su huella. */
    public record UsuarioResponse(
            long id,
            String email,
            String nombre,
            String rol,
            boolean activo,
            boolean bloqueado,
            Instant bloqueadoHasta,
            boolean cambiarClave) {

        static UsuarioResponse de(UsuarioAdministrado usuario, Instant ahora) {
            boolean bloqueado = usuario.bloqueadoEn(ahora);
            return new UsuarioResponse(
                    usuario.id(),
                    usuario.email(),
                    usuario.nombre(),
                    usuario.rol(),
                    usuario.activo(),
                    bloqueado,
                    bloqueado ? usuario.bloqueadoHasta() : null,
                    usuario.cambiarClave());
        }
    }

    /** El cuerpo de {@code postUsuarios}. */
    public record UsuarioNuevoRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(max = 200) String nombre,
            @NotNull @Pattern(regexp = ROLES) String rol,
            @NotNull Boolean activo,
            @Size(max = 256) String claveTemporal) {

        @Override
        public String toString() {
            return "UsuarioNuevoRequest[rol=" + rol + ", activo=" + activo + "]";
        }
    }

    /** El cuerpo de {@code patchUsuariosX}: lo que no llega no cambia. */
    public record UsuarioCambioRequest(
            @Email @Size(max = 254) @Pattern(regexp = ".*\\S.*")
            String email,

            @Size(max = 200) @Pattern(regexp = ".*\\S.*") String nombre,
            @Pattern(regexp = ROLES) String rol,
            Boolean activo,
            @Size(max = 256) String claveTemporal) {

        @Override
        public String toString() {
            return "UsuarioCambioRequest[rol=" + rol + ", activo=" + activo + "]";
        }
    }
}
