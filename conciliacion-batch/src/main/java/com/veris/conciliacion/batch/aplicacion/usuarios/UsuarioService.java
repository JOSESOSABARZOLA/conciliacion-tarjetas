package com.veris.conciliacion.batch.aplicacion.usuarios;

import com.veris.conciliacion.batch.aplicacion.auditoria.AuditoriaQueryService;
import com.veris.conciliacion.batch.aplicacion.auditoria.AuditoriaService;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService.UsuarioAdministrado;
import com.veris.conciliacion.batch.persistencia.usuarios.Usuario;
import com.veris.conciliacion.batch.persistencia.usuarios.UsuarioRepository;
import com.veris.conciliacion.core.puertos.Reloj;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * El dueño de {@code usuarios}: altas, cambios y contraseñas de las cuentas propias provisionales (DEC-075, DEC-076).
 * Recibe las contraseñas ya convertidas en huella: no ve ninguna contraseña. Cada cambio queda en la auditoría, sin la
 * contraseña, sin su huella y sin datos personales.
 */
@Service
public class UsuarioService {

    /** Los roles de persona (SEC-021); {@code SISTEMA} lo crean las semillas. */
    public static final Set<String> ROLES_DE_PERSONA = Set.of("ANALISTA", "CONTADORA", "AUDITOR", "ADMIN");

    private static final String ADMIN = "ADMIN";
    private static final String TABLA = "usuarios";
    private static final String ADMINISTRADOR_RECUPERADO = "ADMINISTRADOR_RECUPERADO";

    private final UsuarioRepository usuarios;
    private final AuditoriaService auditoria;
    private final AuditoriaQueryService historial;
    private final Reloj reloj;

    public UsuarioService(
            UsuarioRepository usuarios, AuditoriaService auditoria, AuditoriaQueryService historial, Reloj reloj) {
        this.usuarios = usuarios;
        this.auditoria = auditoria;
        this.historial = historial;
        this.reloj = reloj;
    }

    /**
     * Da de alta un usuario si no existe otro con ese correo, y devuelve su identificador. Para las semillas del perfil
     * local: sin contraseña y sin auditoría.
     *
     * @throws IllegalArgumentException si el rol no es de persona
     */
    @Transactional
    public long asegurar(String email, String nombre, String rol) {
        validarRol(rol);
        String correo = normalizar(email);
        usuarios.crearSiNoExiste(correo, nombre, rol);
        return usuarios.findByEmail(correo)
                .orElseThrow(() -> new IllegalStateException("No se pudo dar de alta " + correo))
                .getId();
    }

    /**
     * Lo que el administrador da al crear un usuario.
     *
     * @param claveHash huella de la contraseña temporal; nula en el perfil local, donde no hay contraseñas
     */
    public record NuevoUsuario(String email, String nombre, String rol, boolean activo, String claveHash) {}

    /**
     * Da de alta un usuario (OPA-071). Con contraseña, debe cambiarla en su primer ingreso.
     *
     * @param porUsuarioId quien lo da de alta: el administrador, o el SISTEMA para el primer administrador
     * @throws UsuarioRepetido si ya hay un usuario con ese correo
     */
    @Transactional
    public UsuarioAdministrado crear(NuevoUsuario nuevo, long porUsuarioId) {
        validarRol(nuevo.rol());
        String correo = normalizar(nuevo.email());
        if (usuarios.findByEmail(correo).isPresent()) {
            throw new UsuarioRepetido("Ya existe un usuario con ese correo");
        }
        boolean conClave = nuevo.claveHash() != null;
        usuarios.crear(correo, nuevo.nombre().strip(), nuevo.rol(), nuevo.activo(), nuevo.claveHash(), conClave);
        Usuario creado = usuarios.findByEmail(correo)
                .orElseThrow(() -> new IllegalStateException("No se pudo dar de alta el usuario"));
        auditoria.registrar(
                porUsuarioId,
                "USUARIO_CREADO",
                TABLA,
                creado.getId(),
                Map.of(
                        "rol", nuevo.rol(),
                        "activo", String.valueOf(nuevo.activo()),
                        "claveTemporal", String.valueOf(conClave)));
        return UsuarioQueryService.administrado(creado);
    }

    /**
     * Lo que el administrador cambia de un usuario (OPA-072). Lo nulo no cambia.
     *
     * @param claveHash huella de una contraseña temporal: desbloquea y obliga a cambiarla en el siguiente ingreso
     */
    public record CambioDeUsuario(String email, String nombre, String rol, Boolean activo, String claveHash) {}

    /**
     * Cambia un usuario. El administrador no puede desactivarse ni quitarse su rol: siempre queda uno que administre.
     *
     * @param porUsuarioId el administrador que lo cambia
     * @throws UsuarioNoEncontrado si no existe o es el técnico {@code SISTEMA}
     * @throws UsuarioRepetido si el correo nuevo es de otro usuario
     * @throws UsuarioPropio si el administrador intenta desactivarse o quitarse su rol
     */
    @Transactional
    public UsuarioAdministrado modificar(long id, CambioDeUsuario cambio, long porUsuarioId) {
        Usuario actual = usuarios.bloquearFila(id)
                .filter(usuario -> ROLES_DE_PERSONA.contains(usuario.getRol()))
                .orElseThrow(() -> new UsuarioNoEncontrado("El usuario " + id + " no existe"));
        String email = cambio.email() == null ? actual.getEmail() : normalizar(cambio.email());
        String nombre =
                cambio.nombre() == null ? actual.getNombre() : cambio.nombre().strip();
        String rol = cambio.rol() == null ? actual.getRol() : cambio.rol();
        boolean activo = cambio.activo() == null ? actual.isActivo() : cambio.activo();
        validarRol(rol);
        if (id == porUsuarioId && (!activo || !ADMIN.equals(rol))) {
            throw new UsuarioPropio("El administrador no puede desactivarse ni quitarse su propio rol");
        }
        if (!email.equals(actual.getEmail()) && usuarios.existsByEmailAndIdNot(email, id)) {
            throw new UsuarioRepetido("El correo ya es de otro usuario");
        }
        List<String> campos = new ArrayList<>();
        Map<String, String> contexto = new LinkedHashMap<>();
        if (!email.equals(actual.getEmail())) {
            campos.add("email");
        }
        if (!nombre.equals(actual.getNombre())) {
            campos.add("nombre");
        }
        if (!rol.equals(actual.getRol())) {
            campos.add("rol");
            contexto.put("rolAnterior", actual.getRol());
            contexto.put("rolNuevo", rol);
        }
        if (activo != actual.isActivo()) {
            campos.add("activo");
            contexto.put("activo", String.valueOf(activo));
        }
        if (!campos.isEmpty()) {
            usuarios.modificar(id, email, nombre, rol, activo);
            contexto.put("campos", String.join(",", campos));
            auditoria.registrar(porUsuarioId, "USUARIO_MODIFICADO", TABLA, id, contexto);
        }
        if (cambio.claveHash() != null) {
            usuarios.fijarClave(id, cambio.claveHash(), true);
            auditoria.registrar(porUsuarioId, "USUARIO_CLAVE_RESTABLECIDA", TABLA, id, Map.of());
        }
        return usuarios.findById(id)
                .map(UsuarioQueryService::administrado)
                .orElseThrow(() -> new UsuarioNoEncontrado("El usuario " + id + " no existe"));
    }

    /**
     * Lo que hizo una solicitud de recuperación del administrador.
     *
     * @param aplicada {@code true} si fijó la contraseña ahora; {@code false} si esa solicitud ya se había aplicado
     */
    public record Recuperacion(long usuarioId, boolean aplicada) {}

    /**
     * Recupera a un administrador con la contraseña temporal que da TI (AP-518): debe cambiarla al entrar; los
     * intentos vuelven a cero, se quita el bloqueo y, si estaba inactivo, se reactiva. La solicitud se identifica por
     * su {@code hasta} y se aplica una sola vez. Lo firma el SISTEMA, sin la contraseña.
     *
     * @param solicitud el {@code hasta} de la solicitud, tal como llegó
     * @throws UsuarioNoEncontrado si el correo no es de un administrador
     */
    @Transactional
    public Recuperacion recuperarAdministrador(String email, String claveHash, String solicitud) {
        Usuario admin = usuarios.bloquearFilaPorEmail(normalizar(email))
                .filter(usuario -> ADMIN.equals(usuario.getRol()))
                .orElseThrow(() -> new UsuarioNoEncontrado("El correo no es de un administrador"));
        if (historial.yaRegistrado(ADMINISTRADOR_RECUPERADO, TABLA, admin.getId(), "hasta", solicitud)) {
            return new Recuperacion(admin.getId(), false);
        }
        boolean reactivado = !admin.isActivo();
        if (reactivado) {
            usuarios.modificar(admin.getId(), admin.getEmail(), admin.getNombre(), ADMIN, true);
        }
        usuarios.fijarClave(admin.getId(), claveHash, true);
        Map<String, String> contexto = new LinkedHashMap<>();
        contexto.put("hasta", solicitud);
        contexto.put("reactivado", String.valueOf(reactivado));
        auditoria.registrarDelSistema(ADMINISTRADOR_RECUPERADO, TABLA, admin.getId(), contexto);
        return new Recuperacion(admin.getId(), true);
    }

    /**
     * Crea el primer administrador con lo que da TI al instalar (DEC-075 §2.2), solo si no hay ningún administrador
     * activo. Debe cambiar su contraseña en el primer ingreso. Lo firma el SISTEMA.
     *
     * @return su identificador, o vacío si ya había un administrador activo
     * @throws UsuarioRepetido si el correo ya es de otro usuario
     */
    @Transactional
    public Optional<Long> crearAdministradorInicial(String email, String nombre, String claveHash, long sistemaId) {
        if (usuarios.existsByRolAndActivoTrue(ADMIN)) {
            return Optional.empty();
        }
        return Optional.of(crear(new NuevoUsuario(email, nombre, ADMIN, true, claveHash), sistemaId)
                .id());
    }

    /**
     * Cuenta un intento fallido (DEC-075; AP-516). Al llegar al máximo, la cuenta queda bloqueada durante el tiempo
     * dado; pasado ese tiempo, la cuenta empieza a contar de nuevo.
     *
     * @return hasta cuándo queda bloqueada, si este intento la bloqueó o ya lo estaba
     */
    @Transactional
    public Optional<Instant> registrarFallo(long id, int maximo, Duration bloqueo) {
        Usuario usuario =
                usuarios.bloquearFila(id).orElseThrow(() -> new UsuarioNoEncontrado("El usuario " + id + " no existe"));
        Instant ahora = reloj.ahora();
        Instant hasta = usuario.getBloqueadoHasta();
        if (hasta != null && hasta.isAfter(ahora)) {
            return Optional.of(hasta);
        }
        int intentos = (hasta == null ? usuario.getIntentosFallidos() : 0) + 1;
        if (intentos < maximo) {
            usuarios.fijarIntentos(id, intentos, null);
            return Optional.empty();
        }
        Instant nuevoHasta = ahora.plus(bloqueo);
        usuarios.fijarIntentos(id, intentos, nuevoHasta);
        auditoria.registrarDelSistema(
                "CUENTA_BLOQUEADA",
                TABLA,
                id,
                Map.of("intentos", String.valueOf(intentos), "minutos", String.valueOf(bloqueo.toMinutes())));
        return Optional.of(nuevoHasta);
    }

    /** Un acceso correcto: los intentos vuelven a cero. */
    @Transactional
    public void registrarAcceso(long id) {
        usuarios.fijarIntentos(id, 0, null);
    }

    /** El usuario cambia su propia contraseña (OPA-094): ya no tiene que cambiarla. */
    @Transactional
    public void cambiarClavePropia(long id, String claveHash) {
        if (usuarios.fijarClave(id, claveHash, false) != 1) {
            throw new UsuarioNoEncontrado("El usuario " + id + " no existe");
        }
        auditoria.registrar(id, "CLAVE_CAMBIADA", TABLA, id, Map.of());
    }

    /** Guarda la huella más fuerte de la misma contraseña, al entrar (DEC-076 §2.3). */
    @Transactional
    public void renovarHuella(long id, String claveHash) {
        usuarios.renovarHuella(id, claveHash);
    }

    private static void validarRol(String rol) {
        if (!ROLES_DE_PERSONA.contains(rol)) {
            throw new IllegalArgumentException("Rol de persona no válido: " + rol);
        }
    }

    /** Los correos se guardan y se buscan en minúsculas y sin espacios alrededor. */
    static String normalizar(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }
}
