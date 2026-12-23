package com.veris.conciliacion.api.integracion.web;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.veris.conciliacion.api.integracion.BaseDeDatosDePrueba;
import com.veris.conciliacion.api.integracion.ConfiguracionDePrueba;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioService;
import java.util.UUID;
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
 * La gestión de usuarios sin contraseñas, como en el perfil {@code local} (AP-192; DEC-075): el modo es de prueba, el
 * alta no pide contraseña temporal y cambiar la contraseña no existe. Las pruebas no usan perfil (P-04).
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
@DisplayName("Usuarios sin contraseñas, como en el perfil local (HU-057; AP-192, DEC-075)")
class UsuariosSinContrasenaTest {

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
            "CP-057-01-8 Sin contraseñas, el modo es de prueba, el administrador da de alta sin contraseña temporal y"
                    + " cambiar la contraseña no existe")
    void sinContrasenas() throws Exception {
        mvc.perform(get("/api/v1/auth/modo"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.modo").value("PRUEBA"))
                .andExpect(jsonPath("$.claveLongitudMinima").doesNotExist());

        String correo = "local-" + UUID.randomUUID().toString().substring(0, 8) + "@sintetico.invalid";
        mvc.perform(post("/api/v1/usuarios")
                        .with(UsuariosDePrueba.sesion(usuarios, "ADMIN"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + correo
                                + "\",\"nombre\":\"Alta local\",\"rol\":\"AUDITOR\",\"activo\":true}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.cambiarClave").value(false));

        mvc.perform(post("/api/v1/auth/clave")
                        .with(UsuariosDePrueba.sesion(usuarios, "ADMIN"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"claveActual\":\"x\",\"claveNueva\":\"y\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/usuarios").with(UsuariosDePrueba.sesion(usuarios, "ANALISTA")))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post("/api/v1/usuarios")
                                .with(UsuariosDePrueba.sesion(usuarios, "ADMIN"))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"email\":\"x@sintetico.invalid\",\"nombre\":\"S\",\"rol\":\"SISTEMA\",\"activo\":true}"))
                .andExpect(status().isBadRequest());
    }
}
