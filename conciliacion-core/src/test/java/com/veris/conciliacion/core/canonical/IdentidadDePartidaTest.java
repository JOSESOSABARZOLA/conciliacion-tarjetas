package com.veris.conciliacion.core.canonical;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** La identidad provisional de una cuenta por cobrar del reporte de BC (DEC-006 §3; DATA_MODEL_CHANGE_PROPOSAL §2.2). */
@DisplayName("Identidad de la cuenta por cobrar (DEC-006)")
class IdentidadDePartidaTest {

    private static final Money VALOR = Money.de("125.50");

    @Test
    @DisplayName("DEC-006 §3 La huella es el SHA-256 de lote, voucher, autorización, asiento y valor, unidos con |")
    void huellaDeLosCincoCampos() throws NoSuchAlgorithmException {
        String esperada = HexFormat.of()
                .formatHex(MessageDigest.getInstance("SHA-256")
                        .digest("777|4521|99881|AS-1|125.50".getBytes(StandardCharsets.UTF_8)));

        assertThat(IdentidadDePartida.huella("777", "4521", "99881", "AS-1", VALOR))
                .isEqualTo(esperada)
                .matches("^[0-9a-f]{64}$");
        assertThat(IdentidadDePartida.REGLA).isEqualTo("PROVISIONAL-1");
    }

    @Test
    @DisplayName("DEC-006 p. 1 La misma cuenta por cobrar tiene la misma huella en otra carga")
    void estableEntreCargas() {
        assertThat(IdentidadDePartida.huella("777", "4521", "99881", "AS-1", Money.de("125.5")))
                .isEqualTo(IdentidadDePartida.huella("777", "4521", "99881", "AS-1", VALOR));
    }

    @Test
    @DisplayName("DEC-006 §3 Cambiar cualquiera de los cinco campos cambia la identidad")
    void cadaCampoCuenta() {
        String base = IdentidadDePartida.huella("777", "4521", "99881", "AS-1", VALOR);

        assertThat(List.of(
                        IdentidadDePartida.huella("778", "4521", "99881", "AS-1", VALOR),
                        IdentidadDePartida.huella("777", "4522", "99881", "AS-1", VALOR),
                        IdentidadDePartida.huella("777", "4521", "99882", "AS-1", VALOR),
                        IdentidadDePartida.huella("777", "4521", "99881", "AS-2", VALOR),
                        IdentidadDePartida.huella("777", "4521", "99881", "AS-1", Money.de("125.51"))))
                .doesNotContain(base)
                .doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("DEC-006 §3 Un campo vacío cuenta como texto vacío, y no se confunde con el campo de al lado")
    void vaciosComoTextoVacio() throws NoSuchAlgorithmException {
        String esperada = HexFormat.of()
                .formatHex(MessageDigest.getInstance("SHA-256")
                        .digest("777||99881||125.50".getBytes(StandardCharsets.UTF_8)));

        assertThat(IdentidadDePartida.huella("777", null, "99881", null, VALOR)).isEqualTo(esperada);
        assertThat(IdentidadDePartida.huella("77", "74521", "99881", "AS-1", VALOR))
                .isNotEqualTo(IdentidadDePartida.huella("777", "4521", "99881", "AS-1", VALOR));
    }

    @Test
    @DisplayName("DEC-006 p. 2 Las identidades repetidas en una carga son todas las que aparecen más de una vez")
    void repetidas() {
        assertThat(IdentidadDePartida.repetidas(List.of("a", "b", "a", "c", "c", "c")))
                .containsExactlyInAnyOrder("a", "c");
        assertThat(IdentidadDePartida.repetidas(List.of("a", "b"))).isEmpty();
    }
}
