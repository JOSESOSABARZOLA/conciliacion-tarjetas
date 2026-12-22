package com.veris.conciliacion.api.integracion.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.veris.conciliacion.api.acceso.AdministradorInicial;
import com.veris.conciliacion.api.acceso.GestorDeClaves;
import com.veris.conciliacion.api.acceso.PropiedadesRecuperacionDelAdministrador;
import com.veris.conciliacion.api.acceso.RecuperacionDelAdministrador;
import com.veris.conciliacion.api.integracion.BaseDeDatosDePrueba;
import com.veris.conciliacion.api.integracion.ConfiguracionDePrueba;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioService;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioService.NuevoUsuario;
import com.veris.conciliacion.core.puertos.Reloj;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Las cuentas propias provisionales de preproducción (DEC-075, DEC-076; AP-514 a AP-516), con el perfil
 * {@code staging}: contraseña con Argon2id, cambio obligatorio, bloqueo por tiempo, primer administrador y gestión de
 * usuarios. Los usuarios son sintéticos, en el dominio {@code .invalid}.
 */
@Tag("integracion")
@SpringBootTest(
        properties = {
            ConfiguracionDePrueba.ALMACEN,
            ConfiguracionDePrueba.PACKS_RUTA,
            ConfiguracionDePrueba.PACKS_COMMIT,
            ConfiguracionDePrueba.ENTRADA_TAMANO,
            ConfiguracionDePrueba.ENTRADA_FILAS,
            ConfiguracionDePrueba.ENTRADA_MIEMBROS,
            ConfiguracionDePrueba.ENTRADA_DESCOMPRIMIDO,
            ConfiguracionDePrueba.ENTRADA_RELACION,
            ConfiguracionDePrueba.CORRIDA_BLOQUE,
            "conciliacion.acceso.clave.longitud=" + CuentasPropiasTest.LONGITUD,
            "conciliacion.acceso.intentos=" + CuentasPropiasTest.INTENTOS,
            "conciliacion.acceso.bloqueo.minutos=15",
            "conciliacion.admin.inicial.email=" + CuentasPropiasTest.ADMIN_INICIAL,
            "conciliacion.admin.inicial.nombre=Administrador inicial",
            "conciliacion.admin.inicial.clave=" + CuentasPropiasTest.CLAVE_INICIAL
        })
@AutoConfigureMockMvc
@ActiveProfiles("staging")
@DisplayName("Cuentas propias provisionales de preproducción (HU-057; DEC-075, DEC-076)")
class CuentasPropiasTest {

    static final int LONGITUD = 12;
    static final int INTENTOS = 3;
    static final String ADMIN_INICIAL = "admin.inicial@sintetico.invalid";
    static final String CLAVE_INICIAL = "Inicial-Sintetica-2026";
    private static final String CLAVE = "Clave-Sintetica-001";
    private static final String OTRA_CLAVE = "Otra-Clave-Sintetica-002";
    private static final String LOGIN = "/api/v1/auth/login";
    private static final String CAMBIO = "/api/v1/auth/clave";

    @DynamicPropertySource
    static void baseDeDatos(DynamicPropertyRegistry registro) {
        BaseDeDatosDePrueba.registrar(registro);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private UsuarioService usuarios;

    @Autowired
    private UsuarioQueryService consultas;

    @Autowired
    private GestorDeClaves claves;

    @Autowired
    private AdministradorInicial administradorInicial;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private Reloj reloj;

    private static final String CLAVE_DE_TI = "Recuperacion-Sintetica-1";

    @Test
    @DisplayName("CP-057-01-1 El panel sabe que en preproducción se entra con contraseña, y con qué longitud mínima")
    void modoContrasena() throws Exception {
        mvc.perform(get("/api/v1/auth/modo"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.modo").value("CONTRASENA"))
                .andExpect(jsonPath("$.claveLongitudMinima").value(LONGITUD));
    }

    @Test
    @DisplayName(
            "CP-057-01-2 Sin administrador activo, el arranque crea el primero con las variables de TI: debe cambiar"
                    + " su contraseña, se guarda su huella Argon2id y la auditoría no lleva la contraseña")
    void primerAdministrador() throws Exception {
        List<Long> activos = jdbc.queryForList(
                "UPDATE usuarios SET activo = false WHERE rol = 'ADMIN' AND activo RETURNING id", Long.class);
        try {
            jdbc.update("UPDATE usuarios SET email = email || '.' || id WHERE email = ?", ADMIN_INICIAL);
            administradorInicial.run(null);
            assertThat(jdbc.queryForMap(
                            "SELECT rol, activo, cambiar_clave, clave_hash FROM usuarios WHERE email = ?",
                            ADMIN_INICIAL))
                    .containsEntry("rol", "ADMIN")
                    .containsEntry("activo", true)
                    .containsEntry("cambiar_clave", true)
                    .hasEntrySatisfying(
                            "clave_hash",
                            huella -> assertThat((String) huella)
                                    .startsWith("{argon2}$argon2id$v=19$m=19456,t=2,p=1$")
                                    .doesNotContain(CLAVE_INICIAL));
            assertThat(jdbc.queryForObject(
                            "SELECT a.contexto::text FROM auditoria a JOIN usuarios u ON u.id = a.registro_id"
                                    + " WHERE a.accion = 'USUARIO_CREADO' AND u.email = ?",
                            String.class,
                            ADMIN_INICIAL))
                    .contains("\"rol\": \"ADMIN\"")
                    .doesNotContain(CLAVE_INICIAL)
                    .doesNotContain(ADMIN_INICIAL);
            entrar(ADMIN_INICIAL, CLAVE_INICIAL)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.rol").value("ADMIN"))
                    .andExpect(jsonPath("$.cambiarClave").value(true));

            int antes = jdbc.queryForObject("SELECT count(*) FROM usuarios WHERE rol = 'ADMIN'", Integer.class);
            administradorInicial.run(null);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM usuarios WHERE rol = 'ADMIN'", Integer.class))
                    .as("con un administrador activo, no crea otro")
                    .isEqualTo(antes);
        } finally {
            jdbc.update("UPDATE usuarios SET activo = false WHERE email = ?", ADMIN_INICIAL);
            activos.forEach(id -> jdbc.update("UPDATE usuarios SET activo = true WHERE id = ?", id));
        }
    }

    @Test
    @DisplayName(
            "CP-057-01-3 Con contraseña temporal, solo puede ver quién es y cambiarla; la nueva cumple la política y es"
                    + " distinta, y después trabaja con normalidad")
    void cambioObligatorio() throws Exception {
        String correo = nuevo("ANALISTA", CLAVE);
        MockHttpSession sesion = sesion(entrar(correo, CLAVE)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cambiarClave").value(true))
                .andReturn());

        mvc.perform(get("/api/v1/usuarios/nombres").session(sesion))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.codigo").value("CLAVE_POR_CAMBIAR"));
        mvc.perform(get("/api/v1/me").session(sesion))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cambiarClave").value(true));

        cambiar(sesion, "equivocada-123456", OTRA_CLAVE)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.codigo").value("CREDENCIALES_NO_VALIDAS"));
        cambiar(sesion, CLAVE, CLAVE)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("CLAVE_NO_VALIDA"));
        cambiar(sesion, CLAVE, "corta")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("CLAVE_NO_VALIDA"))
                .andExpect(jsonPath("$.detalles[0].campo").value("claveNueva"));
        cambiar(sesion, CLAVE, OTRA_CLAVE).andExpect(status().isNoContent());

        mvc.perform(get("/api/v1/usuarios/nombres").session(sesion)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/me").session(sesion))
                .andExpect(jsonPath("$.cambiarClave").value(false));
        assertThat(auditadas(correo, "CLAVE_CAMBIADA")).isEqualTo(1);
        entrar(correo, CLAVE).andExpect(status().isUnauthorized());
        entrar(correo, OTRA_CLAVE)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cambiarClave").value(false));
    }

    @Test
    @DisplayName(
            "CP-057-01-4 Un correo que no existe y una contraseña equivocada responden lo mismo; sin contraseña, la"
                    + " petición no es válida")
    void credencialesNoValidas() throws Exception {
        String correo = nuevo("CONTADORA", CLAVE);
        entrar("nadie@sintetico.invalid", CLAVE)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.codigo").value("CREDENCIALES_NO_VALIDAS"));
        entrar(correo, "equivocada-123456")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.codigo").value("CREDENCIALES_NO_VALIDAS"));
        mvc.perform(post(LOGIN)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + correo + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("PETICION_INVALIDA"));
    }

    @Test
    @DisplayName("CP-057-01-5 Tras los intentos fallidos la cuenta queda bloqueada 15 minutos, aun con la contraseña"
            + " correcta; pasado el tiempo, vuelve a entrar (AP-516)")
    void bloqueoPorTiempo() throws Exception {
        String correo = nuevo("AUDITOR", CLAVE);
        for (int intento = 1; intento < INTENTOS; intento++) {
            entrar(correo, "equivocada-123456").andExpect(jsonPath("$.codigo").value("CREDENCIALES_NO_VALIDAS"));
        }
        entrar(correo, "equivocada-123456")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.codigo").value("CUENTA_BLOQUEADA"))
                .andExpect(jsonPath("$.quePaso").value(org.hamcrest.Matchers.containsString("15 minutos")));
        entrar(correo, CLAVE)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.codigo").value("CUENTA_BLOQUEADA"));
        assertThat(auditadas(correo, "CUENTA_BLOQUEADA")).isEqualTo(1);

        jdbc.update("UPDATE usuarios SET bloqueado_hasta = now() - interval '1 second' WHERE email = ?", correo);
        entrar(correo, CLAVE).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT intentos_fallidos FROM usuarios WHERE email = ?", Integer.class, correo))
                .isZero();
    }

    @Test
    @DisplayName(
            "CP-057-01-6 El administrador da de alta, cambia el rol y da una contraseña temporal que desbloquea; todo"
                    + " queda en la auditoría, sin la contraseña")
    void gestionPorElAdministrador() throws Exception {
        MockHttpSession admin = administrador();
        String correo = "alta-" + UUID.randomUUID().toString().substring(0, 8) + "@sintetico.invalid";

        mvc.perform(post("/api/v1/usuarios")
                        .session(admin)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(alta(correo, null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("CLAVE_NO_VALIDA"));
        mvc.perform(post("/api/v1/usuarios")
                        .session(admin)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(alta(correo, "corta")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("CLAVE_NO_VALIDA"));
        MvcResult creado = mvc.perform(post("/api/v1/usuarios")
                        .session(admin)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(alta(correo, CLAVE)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.rol").value("ANALISTA"))
                .andExpect(jsonPath("$.cambiarClave").value(true))
                .andExpect(jsonPath("$.bloqueado").value(false))
                .andExpect(jsonPath("$.claveTemporal").doesNotExist())
                .andReturn();
        long id = ((Number) JsonPath.read(creado.getResponse().getContentAsString(), "$.id")).longValue();
        mvc.perform(post("/api/v1/usuarios")
                        .session(admin)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(alta(correo.toUpperCase(java.util.Locale.ROOT), CLAVE)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("USUARIO_REPETIDO"));

        mvc.perform(patch("/api/v1/usuarios/" + id)
                        .session(admin)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rol\":\"CONTADORA\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rol").value("CONTADORA"));

        for (int intento = 0; intento < INTENTOS; intento++) {
            entrar(correo, "equivocada-123456");
        }
        mvc.perform(get("/api/v1/usuarios").session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == " + id + ")].bloqueado").value(true))
                .andExpect(jsonPath("$[?(@.rol == 'SISTEMA')]").isEmpty());
        mvc.perform(patch("/api/v1/usuarios/" + id)
                        .session(admin)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"claveTemporal\":\"" + OTRA_CLAVE + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bloqueado").value(false))
                .andExpect(jsonPath("$.bloqueadoHasta").isEmpty())
                .andExpect(jsonPath("$.cambiarClave").value(true));
        entrar(correo, OTRA_CLAVE)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cambiarClave").value(true));

        assertThat(jdbc.queryForObject(
                        "SELECT contexto::text FROM auditoria WHERE accion = 'USUARIO_MODIFICADO' AND registro_id = ?",
                        String.class,
                        id))
                .contains("ANALISTA")
                .contains("CONTADORA")
                .doesNotContain(correo);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM auditoria WHERE accion = 'USUARIO_CLAVE_RESTABLECIDA' AND registro_id = ?",
                        Integer.class,
                        id))
                .isEqualTo(1);
        assertThat(jdbc.queryForList(
                        "SELECT contexto::text FROM auditoria WHERE registro_id = ? AND tabla = 'usuarios'",
                        String.class,
                        id))
                .noneMatch(contexto -> contexto.contains(CLAVE) || contexto.contains(OTRA_CLAVE));
    }

    @Test
    @DisplayName(
            "CP-057-01-7 El administrador no puede desactivarse ni quitarse su rol, ni editar al SISTEMA; los demás"
                    + " roles no ven la gestión de usuarios")
    void limitesDeLaGestion() throws Exception {
        MockHttpSession admin = administrador();
        long propio = ((Number) JsonPath.read(
                        mvc.perform(get("/api/v1/me").session(admin))
                                .andReturn()
                                .getResponse()
                                .getContentAsString(),
                        "$.id"))
                .longValue();
        mvc.perform(patch("/api/v1/usuarios/" + propio)
                        .session(admin)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"activo\":false}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("USUARIO_PROPIO"));
        mvc.perform(patch("/api/v1/usuarios/" + propio)
                        .session(admin)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rol\":\"ANALISTA\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("USUARIO_PROPIO"));
        mvc.perform(patch("/api/v1/usuarios/" + consultas.idDelSistema())
                        .session(admin)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"activo\":false}"))
                .andExpect(status().isNotFound());

        String analista = nuevo("ANALISTA", CLAVE);
        MockHttpSession sesion = sesion(entrar(analista, CLAVE).andReturn());
        cambiar(sesion, CLAVE, OTRA_CLAVE).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/usuarios").session(sesion))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.codigo").value("ROL_SIN_PERMISO"));
        mvc.perform(get("/api/v1/usuarios/nombres").session(sesion)).andExpect(status().isOk());
    }

    /** Un administrador con su contraseña ya cambiada, con la sesión abierta. */
    private MockHttpSession administrador() throws Exception {
        String correo = nuevo("ADMIN", CLAVE);
        MockHttpSession sesion = sesion(entrar(correo, CLAVE).andReturn());
        cambiar(sesion, CLAVE, OTRA_CLAVE).andExpect(status().isNoContent());
        return sesion;
    }

    /** Da de alta un usuario sintético con contraseña temporal y devuelve su correo. */
    private String nuevo(String rol, String clave) {
        String correo = rol.toLowerCase(java.util.Locale.ROOT) + "-"
                + UUID.randomUUID().toString().substring(0, 8) + "@sintetico.invalid";
        usuarios.crear(
                new NuevoUsuario(correo, "Prueba " + rol, rol, true, claves.huellaDeNueva(clave, "clave")),
                consultas.idDelSistema());
        return correo;
    }

    @Test
    @DisplayName("CP-057-01-15 La recuperación de TI da una contraseña temporal al administrador: lo desbloquea, lo"
            + " reactiva, debe cambiarla al entrar y la auditoría la firma el SISTEMA sin la contraseña")
    void recuperacionDelAdministrador() throws Exception {
        String admin = nuevo("ADMIN", CLAVE);
        jdbc.update(
                "UPDATE usuarios SET activo = false, intentos_fallidos = 3, bloqueado_hasta = now() + interval '1 hour'"
                        + " WHERE email = ?",
                admin);
        String hasta = enUnaHora();

        recuperacion(admin, CLAVE_DE_TI, hasta).run(null);

        assertThat(jdbc.queryForMap(
                        "SELECT activo, cambiar_clave, intentos_fallidos, bloqueado_hasta FROM usuarios WHERE email = ?",
                        admin))
                .containsEntry("activo", true)
                .containsEntry("cambiar_clave", true)
                .containsEntry("intentos_fallidos", 0)
                .containsEntry("bloqueado_hasta", null);
        assertThat(jdbc.queryForObject(
                        "SELECT u.rol FROM auditoria a JOIN usuarios u ON u.id = a.usuario_id"
                                + " JOIN usuarios r ON r.id = a.registro_id"
                                + " WHERE a.accion = 'ADMINISTRADOR_RECUPERADO' AND r.email = ?",
                        String.class,
                        admin))
                .isEqualTo("SISTEMA");
        assertThat(contextoDeLaRecuperacion(admin))
                .contains("\"hasta\": \"" + hasta + "\"")
                .contains("\"reactivado\": \"true\"")
                .doesNotContain(CLAVE_DE_TI)
                .doesNotContain(admin)
                .doesNotContain("argon2");
        entrar(admin, CLAVE).andExpect(status().isUnauthorized());
        entrar(admin, CLAVE_DE_TI)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cambiarClave").value(true));
    }

    @Test
    @DisplayName(
            "CP-057-01-16 Una solicitud de recuperación se aplica una sola vez: un reinicio con las mismas variables no"
                    + " vuelve a cambiar la contraseña")
    void recuperacionDeUnSoloUso() throws Exception {
        String admin = nuevo("ADMIN", CLAVE);
        String hasta = enUnaHora();
        recuperacion(admin, CLAVE_DE_TI, hasta).run(null);
        MockHttpSession sesion =
                sesion(entrar(admin, CLAVE_DE_TI).andExpect(status().isOk()).andReturn());
        cambiar(sesion, CLAVE_DE_TI, OTRA_CLAVE).andExpect(status().isNoContent());

        recuperacion(admin, CLAVE_DE_TI, hasta).run(null);

        entrar(admin, CLAVE_DE_TI).andExpect(status().isUnauthorized());
        entrar(admin, OTRA_CLAVE)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cambiarClave").value(false));
        assertThat(auditadas(admin, "ADMINISTRADOR_RECUPERADO")).isEqualTo(1);

        recuperacion(admin, CLAVE_DE_TI, enUnaHora().replace(":00Z", ":01Z")).run(null);
        assertThat(auditadas(admin, "ADMINISTRADOR_RECUPERADO"))
                .as("otra solicitud, con otro hasta, sí se aplica")
                .isEqualTo(2);
    }

    @Test
    @DisplayName("CP-057-01-17 Una solicitud vencida no cambia nada ni impide el arranque")
    void recuperacionVencida() throws Exception {
        String admin = nuevo("ADMIN", CLAVE);
        String vencida = reloj.ahora().minus(Duration.ofMinutes(1)).toString();

        recuperacion(admin, CLAVE_DE_TI, vencida).run(null);

        entrar(admin, CLAVE_DE_TI).andExpect(status().isUnauthorized());
        entrar(admin, CLAVE).andExpect(status().isOk());
        assertThat(auditadas(admin, "ADMINISTRADOR_RECUPERADO")).isZero();
    }

    @Test
    @DisplayName("CP-057-01-18 La recuperación solo sirve para un administrador: con otro correo, no arranca")
    void recuperacionSoloDeAdministradores() throws Exception {
        String analista = nuevo("ANALISTA", CLAVE);

        for (String correo : List.of(analista, "nadie-" + UUID.randomUUID() + "@sintetico.invalid")) {
            assertThatThrownBy(
                            () -> recuperacion(correo, CLAVE_DE_TI, enUnaHora()).run(null))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("no es de un administrador");
        }
        entrar(analista, CLAVE_DE_TI).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName(
            "CP-057-01-19 Una solicitud incompleta, con un hasta no válido o a más de 24 horas, o con una contraseña"
                    + " que no cumple la política, impide el arranque sin decir la contraseña")
    void recuperacionIncorrecta() {
        String admin = "admin-" + UUID.randomUUID() + "@sintetico.invalid";
        String lejos = reloj.ahora().plus(Duration.ofHours(25)).toString();

        assertThatThrownBy(() -> new RecuperacionDelAdministrador(
                                new PropiedadesRecuperacionDelAdministrador(admin, CLAVE_DE_TI, null),
                                claves,
                                usuarios,
                                reloj)
                        .run(null))
                .hasMessageContaining("las tres juntas");
        assertThatThrownBy(() -> recuperacion(admin, CLAVE_DE_TI, "mañana").run(null))
                .hasMessageContaining("fecha y hora con su zona");
        assertThatThrownBy(() -> recuperacion(admin, CLAVE_DE_TI, lejos).run(null))
                .hasMessageContaining("24 horas");
        assertThatThrownBy(() -> recuperacion(admin, "Pz9-Breve", enUnaHora()).run(null))
                .hasMessageContaining("no cumple la política")
                .hasMessageNotContaining("Pz9-Breve");
        assertThat(new PropiedadesRecuperacionDelAdministrador(admin, CLAVE_DE_TI, "x").toString())
                .doesNotContain(CLAVE_DE_TI)
                .doesNotContain(admin);
    }

    private RecuperacionDelAdministrador recuperacion(String correo, String clave, String hasta) {
        return new RecuperacionDelAdministrador(
                new PropiedadesRecuperacionDelAdministrador(correo, clave, hasta), claves, usuarios, reloj);
    }

    /** Dentro de una hora, en minutos exactos y en UTC, como lo escribiría TI. */
    private String enUnaHora() {
        return reloj.ahora()
                .plus(Duration.ofHours(1))
                .truncatedTo(java.time.temporal.ChronoUnit.MINUTES)
                .toString();
    }

    private String contextoDeLaRecuperacion(String correo) {
        return jdbc.queryForObject(
                "SELECT a.contexto::text FROM auditoria a JOIN usuarios u ON u.id = a.registro_id"
                        + " WHERE a.accion = 'ADMINISTRADOR_RECUPERADO' AND u.email = ?",
                String.class,
                correo);
    }

    private ResultActions entrar(String correo, String clave) throws Exception {
        return mvc.perform(post(LOGIN)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + correo + "\",\"password\":\"" + clave + "\"}"));
    }

    private ResultActions cambiar(MockHttpSession sesion, String actual, String nueva) throws Exception {
        return mvc.perform(post(CAMBIO)
                .session(sesion)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"claveActual\":\"" + actual + "\",\"claveNueva\":\"" + nueva + "\"}"));
    }

    private static MockHttpSession sesion(MvcResult resultado) {
        MockHttpSession sesion = (MockHttpSession) resultado.getRequest().getSession(false);
        assertThat(sesion).as("el acceso abre una sesión").isNotNull();
        return sesion;
    }

    private static String alta(String correo, String clave) {
        return "{\"email\":\"" + correo + "\",\"nombre\":\"Alta sintetica\",\"rol\":\"ANALISTA\",\"activo\":true"
                + (clave == null ? "" : ",\"claveTemporal\":\"" + clave + "\"") + "}";
    }

    private int auditadas(String correo, String accion) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM auditoria a JOIN usuarios u ON u.id = a.registro_id"
                        + " WHERE a.tabla = 'usuarios' AND a.accion = ? AND u.email = ?",
                Integer.class,
                accion,
                correo);
    }
}
