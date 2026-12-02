package com.veris.conciliacion.api.integracion.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.veris.conciliacion.api.integracion.BaseDeDatosDePrueba;
import com.veris.conciliacion.api.integracion.ConfiguracionDePrueba;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioService;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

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
@DisplayName("Reglas por liquidador (SCR-018; HU-060)")
class ReglasTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @DynamicPropertySource
    static void baseDeDatos(DynamicPropertyRegistry registro) {
        BaseDeDatosDePrueba.registrar(registro);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private UsuarioService usuarios;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("CP-060-01-4 Cada liquidador muestra su versión vigente con su configuración registrada y los"
            + " parámetros efectivos del pack común; cualquier rol puede verlo")
    void versionVigente() throws Exception {
        long diners = jdbc.queryForObject("SELECT id FROM bancos WHERE codigo = 'diners'", Long.class);

        String versiones = mvc.perform(get("/api/v1/bank-packs")
                        .param("bancoId", Long.toString(diners))
                        .with(UsuariosDePrueba.sesion(usuarios, "ANALISTA")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        List<Map<String, Object>> deDiners = JsonPath.read(versiones, "$[?(@.vigente == true)]");
        assertThat(deDiners).hasSize(1);
        assertThat(deDiners.getFirst()).containsEntry("ambito", "LIQUIDADOR").containsEntry("bancoId", (int) diners);
        long vigente = ((Number) deDiners.getFirst().get("id")).longValue();

        mvc.perform(get("/api/v1/bank-packs/" + vigente).with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.vigente").value(true))
                .andExpect(jsonPath("$.config.ambito").value("LIQUIDADOR"))
                .andExpect(jsonPath("$.config.archivos['bank.yaml']").exists())
                .andExpect(jsonPath("$.config.archivos['matching.yaml']").exists())
                .andExpect(jsonPath("$.parametrosEfectivos[?(@.clave == 'perfiles_excluidos')].origen")
                        .value(org.hamcrest.Matchers.contains("PACK")))
                .andExpect(jsonPath("$.parametrosEfectivos[?(@.clave == 'perfiles_excluidos')].versionId")
                        .value(org.hamcrest.Matchers.contains(org.hamcrest.Matchers.nullValue())));

        String todas = mvc.perform(get("/api/v1/bank-packs").with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(JsonPath.<List<Object>>read(todas, "$[?(@.ambito == 'COMUN' && @.vigente == true)]"))
                .hasSize(1);
        mvc.perform(get("/api/v1/bank-packs/999999999").with(UsuariosDePrueba.sesion(usuarios, "AUDITOR")))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("CP-060-01-5 Ver diferencias entre dos versiones del mismo liquidador muestra cada cambio; con otro"
            + " ámbito o liquidador se rechaza")
    void diferencias() throws Exception {
        Map<String, Object> vigente = jdbc.queryForMap("SELECT id, banco_id, config::text AS config FROM bank_packs"
                + " WHERE ambito = 'LIQUIDADOR' AND banco_id = (SELECT id FROM bancos WHERE codigo = 'diners')"
                + " ORDER BY desplegado_at DESC, id DESC LIMIT 1");
        ObjectNode config = (ObjectNode) JSON.readTree((String) vigente.get("config"));
        ObjectNode banco = (ObjectNode) config.path("archivos").path("bank.yaml");
        banco.put("pack_version", "0.0.1-anterior");
        banco.put("solo_en_la_anterior", true);
        String texto = JSON.writeValueAsString(config);
        Long anterior = jdbc.queryForObject(
                "INSERT INTO bank_packs (ambito, banco_id, pack_version, git_commit, pack_hash, schema_version, config,"
                        + " desplegado_at) VALUES ('LIQUIDADOR', ?, ?, 'prueba', ?, 1, CAST(? AS jsonb),"
                        + " now() - interval '1 day') RETURNING id",
                Long.class,
                vigente.get("banco_id"),
                "0.0.1-anterior-" + UUID.randomUUID(),
                sha256(texto + UUID.randomUUID()),
                texto);
        long actual = ((Number) vigente.get("id")).longValue();

        String cuerpo = mvc.perform(get("/api/v1/bank-packs/" + actual + "/diff")
                        .param("contra", Long.toString(anterior))
                        .with(UsuariosDePrueba.sesion(usuarios, "CONTADORA")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        List<Map<String, Object>> cambios = JsonPath.read(cuerpo, "$");
        assertThat(cambios)
                .anySatisfy(cambio -> assertThat(cambio)
                        .containsEntry("archivo", "bank.yaml")
                        .containsEntry("ruta", "/pack_version")
                        .containsEntry("cambio", "CAMBIADO")
                        .containsEntry("antes", "0.0.1-anterior"))
                .anySatisfy(cambio -> assertThat(cambio)
                        .containsEntry("ruta", "/solo_en_la_anterior")
                        .containsEntry("cambio", "QUITADO")
                        .containsEntry("despues", null));

        long comun = jdbc.queryForObject("SELECT min(id) FROM bank_packs WHERE ambito = 'COMUN'", Long.class);
        mvc.perform(get("/api/v1/bank-packs/" + actual + "/diff")
                        .param("contra", Long.toString(comun))
                        .with(UsuariosDePrueba.sesion(usuarios, "CONTADORA")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("PETICION_INVALIDA"));
        mvc.perform(get("/api/v1/bank-packs/" + actual + "/diff")
                        .param("contra", Long.toString(actual))
                        .with(UsuariosDePrueba.sesion(usuarios, "CONTADORA")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    private static String sha256(String texto) throws Exception {
        return HexFormat.of()
                .formatHex(MessageDigest.getInstance("SHA-256")
                        .digest(texto.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }
}
