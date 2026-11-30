package com.veris.conciliacion.api.integracion.web;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.veris.conciliacion.api.integracion.BaseDeDatosDePrueba;
import com.veris.conciliacion.api.integracion.ConfiguracionDePrueba;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Seguridad de la API sin el perfil {@code local} (DEC-020 a DEC-022; AP-192): sin sesión no se entra, los cambios
 * exigen el token antifalsificación, cada rol hace solo lo suyo, y el acceso de prueba no existe.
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
            ConfiguracionDePrueba.CORRIDA_BLOQUE
        })
@AutoConfigureMockMvc
@DisplayName("Seguridad de la API del panel (DEC-020 a DEC-022)")
class SeguridadDelPanelTest {

    private static final String PROBLEMA = "application/problem+json";
    private static final String CORRIDA = "{\"bancoId\": 1, \"corteId\": 1}";

    @DynamicPropertySource
    static void baseDeDatos(DynamicPropertyRegistry registro) {
        BaseDeDatosDePrueba.registrar(registro);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private UsuarioService usuarios;

    @Test
    @DisplayName(
            "CP-SEC020-1 Sin sesión no se entra: 401 SESION_REQUERIDA, con X-Request-Id y el token antifalsificación")
    void sinSesion() throws Exception {
        mvc.perform(get("/api/v1/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(PROBLEMA))
                .andExpect(jsonPath("$.codigo").value("SESION_REQUERIDA"))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.requestId").isNotEmpty())
                .andExpect(header().exists("X-Request-Id"))
                .andExpect(cookie().exists("XSRF-TOKEN"))
                .andExpect(cookie().httpOnly("XSRF-TOKEN", false))
                .andExpect(cookie().secure("XSRF-TOKEN", true))
                .andExpect(cookie().sameSite("XSRF-TOKEN", "Strict"));
    }

    @Test
    @DisplayName("CP-SEC031-2 Un cambio sin el token antifalsificación se niega: 403 CSRF_INVALIDO")
    void sinToken() throws Exception {
        mvc.perform(post("/api/v1/corridas")
                        .with(UsuariosDePrueba.sesion(usuarios, "ANALISTA"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CORRIDA))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.codigo").value("CSRF_INVALIDO"));
    }

    @Test
    @DisplayName("CP-SEC020-2 El permiso se comprueba en el servidor: el auditor consulta, pero no lanza ni genera")
    void permisosPorRol() throws Exception {
        mvc.perform(get("/api/v1/bancos").with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(header().exists("X-Request-Id"))
                .andExpect(jsonPath("$[?(@.codigo == 'diners')].nombre").exists());
        mvc.perform(post("/api/v1/corridas")
                        .with(UsuariosDePrueba.sesion(usuarios, "AUDITOR"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CORRIDA))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.codigo").value("ROL_SIN_PERMISO"));
        mvc.perform(get("/api/v1/exportaciones/1/archivo").with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.codigo").value("ROL_SIN_PERMISO"));
    }

    @Test
    @DisplayName("CP-SEC012-1 Fuera del perfil local, el acceso de prueba no existe")
    void sinAccesoDePrueba() throws Exception {
        mvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\": \"sistema@local\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.codigo").value("RECURSO_NO_ENCONTRADO"));
    }

    @Test
    @DisplayName("AP-192 Un campo desconocido o que falta se rechaza: 400 PETICION_INVALIDA con el campo")
    void peticionNoValida() throws Exception {
        mvc.perform(post("/api/v1/corridas")
                        .with(UsuariosDePrueba.sesion(usuarios, "ANALISTA"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bancoId\": 1, \"corteId\": 1, \"prioridad\": \"ALTA\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("PETICION_INVALIDA"));
        mvc.perform(post("/api/v1/corridas")
                        .with(UsuariosDePrueba.sesion(usuarios, "ANALISTA"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bancoId\": 1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detalles[0].campo").value("corteId"));
        mvc.perform(get("/api/v1/corridas/999999999").with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.codigo").value("RECURSO_NO_ENCONTRADO"));
    }
}
