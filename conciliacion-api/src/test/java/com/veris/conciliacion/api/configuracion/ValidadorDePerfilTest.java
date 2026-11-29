package com.veris.conciliacion.api.configuracion;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("Comprobación del perfil activo (P-01)")
class ValidadorDePerfilTest {

    @ParameterizedTest(name = "P-01 El perfil «{0}» es válido")
    @ValueSource(strings = {"local", "staging", "prod"})
    void aceptaCadaPerfilPermitido(String perfil) {
        assertThatCode(() -> ValidadorDePerfil.validar(perfil)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("P-01 Sin perfil no es válido")
    void rechazaSinPerfil() {
        assertThatThrownBy(ValidadorDePerfil::validar)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ninguno")
                .hasMessageContaining("SPRING_PROFILES_ACTIVE");
    }

    @ParameterizedTest(name = "P-01 El perfil «{0}» no es válido")
    @ValueSource(strings = {"default", "dev", "produccion"})
    void rechazaPerfilDesconocido(String perfil) {
        assertThatThrownBy(() -> ValidadorDePerfil.validar(perfil))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(perfil);
    }

    @Test
    @DisplayName("P-01 Dos perfiles a la vez no son válidos")
    void rechazaDosPerfiles() {
        assertThatThrownBy(() -> ValidadorDePerfil.validar("local", "prod"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("[local, prod]");
    }
}
