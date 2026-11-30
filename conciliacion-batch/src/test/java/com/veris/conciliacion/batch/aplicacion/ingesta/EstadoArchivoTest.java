package com.veris.conciliacion.batch.aplicacion.ingesta;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.veris.conciliacion.core.comun.TransicionInvalida;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

@DisplayName("Máquina de estados del archivo (EST-01)")
class EstadoArchivoTest {

    @Test
    @DisplayName("EST-01 Un archivo recibido se valida o se rechaza")
    void recibido() {
        assertThat(EstadoArchivo.RECIBIDO.pasarA(EstadoArchivo.VALIDADO)).isEqualTo(EstadoArchivo.VALIDADO);
        assertThat(EstadoArchivo.RECIBIDO.pasarA(EstadoArchivo.RECHAZADO)).isEqualTo(EstadoArchivo.RECHAZADO);
    }

    @ParameterizedTest(name = "EST-01 Un archivo {0} no se vuelve a validar")
    @EnumSource(value = EstadoArchivo.class, names = "RECIBIDO", mode = EnumSource.Mode.EXCLUDE)
    void soloSeValidaUnaVez(EstadoArchivo estado) {
        assertThatThrownBy(() -> estado.pasarA(EstadoArchivo.VALIDADO))
                .isInstanceOf(TransicionInvalida.class)
                .hasMessageContaining(estado.name());
    }

    @Test
    @DisplayName("EST-01 Un archivo anulado ya no cambia de estado")
    void anuladoEsFinal() {
        for (EstadoArchivo siguiente : EstadoArchivo.values()) {
            assertThatThrownBy(() -> EstadoArchivo.ANULADO.pasarA(siguiente)).isInstanceOf(TransicionInvalida.class);
        }
    }
}
