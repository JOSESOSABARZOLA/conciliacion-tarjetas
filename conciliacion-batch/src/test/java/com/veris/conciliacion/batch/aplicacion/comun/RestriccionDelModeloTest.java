package com.veris.conciliacion.batch.aplicacion.comun;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.BatchUpdateException;
import java.sql.SQLException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * Cómo se reconoce cada restricción en un error ya armado. La violación real en PostgreSQL la prueban, una por fila de
 * {@code ERROR_HANDLING_DESIGN.md §4}, las pruebas de integración de {@code conciliacion-api}.
 */
@DisplayName("Restricciones del modelo reconocidas por su nombre (TSK-009)")
class RestriccionDelModeloTest {

    @Test
    @DisplayName("TSK-009 Una restricción se reconoce por el campo constraint, aunque el mensaje diga otra cosa")
    void porLaRestriccion() {
        SQLException postgres = new ErrorDelControlador(
                "23505", "un texto cualquiera que nombra ux_corr_en_ejecucion", "ux_expdet_tx", null);

        assertThat(RestriccionDelModelo.de(new DataIntegrityViolationException("duplicada", postgres)))
                .contains(RestriccionDelModelo.EXPORTACION_VIVA);
    }

    @Test
    @DisplayName("TSK-009 El nombre solo en el texto del mensaje no se reconoce")
    void noPorElMensaje() {
        SQLException postgres =
                new ErrorDelControlador("23505", "violates unique constraint \"ux_corr_en_ejecucion\"", null, null);

        assertThat(RestriccionDelModelo.de(postgres)).isEmpty();
        assertThat(RestriccionDelModelo.de(new SQLException("ux_corr_en_ejecucion", "23505")))
                .isEmpty();
    }

    @Test
    @DisplayName("TSK-009 Un trigger se reconoce por su función en el contexto, con esquema o sin él, y en otro idioma")
    void porLaFuncionDelTrigger() {
        assertThat(RestriccionDelModelo.de(new ErrorDelControlador(
                        "P0001", "otro", null, "PL/pgSQL function fn_corte_abierto() line 5 at RAISE")))
                .contains(RestriccionDelModelo.CORTE_CERRADO);
        assertThat(RestriccionDelModelo.de(new ErrorDelControlador(
                        "P0001",
                        "otro",
                        null,
                        "función PL/pgSQL conciliacion.fn_pbv_inmutable() en la línea 8 en RAISE")))
                .contains(RestriccionDelModelo.CAMBIO_NO_PERMITIDO);
    }

    @Test
    @DisplayName(
            "TSK-009 Una función cuyo nombre contiene el de otra no se confunde, ni un error que no es de un trigger")
    void nombreEntero() {
        assertThat(RestriccionDelModelo.de(new ErrorDelControlador(
                        "P0001", "otro", null, "PL/pgSQL function fn_corte_abierto_v2() line 5 at RAISE")))
                .isEmpty();
        assertThat(RestriccionDelModelo.de(new ErrorDelControlador(
                        "22012", "otro", null, "PL/pgSQL function fn_corte_abierto() line 5 at RAISE")))
                .isEmpty();
    }

    @Test
    @DisplayName("TSK-009 El permiso denegado se reconoce por su SQLSTATE; el error de un lote, por el encadenado")
    void permisoYLote() {
        assertThat(RestriccionDelModelo.de(new SQLException("permiso", "42501")))
                .contains(RestriccionDelModelo.PERMISO_DENEGADO);

        BatchUpdateException lote = new BatchUpdateException("lote", "23505", new int[0]);
        lote.setNextException(new ErrorDelControlador("23505", "otro", "ux_err_tx_abierto", null));
        assertThat(RestriccionDelModelo.de(new DataIntegrityViolationException("lote", lote)))
                .contains(RestriccionDelModelo.ERROR_ABIERTO_REPETIDO);
    }

    @Test
    @DisplayName("TSK-009 Una restricción que no tiene traducción propia no se reconoce: queda como error técnico")
    void sinTraduccion() {
        assertThat(RestriccionDelModelo.de(new ErrorDelControlador("23505", "otro", "ux_tc_linea", null)))
                .isEmpty();
        assertThat(RestriccionDelModelo.de(new IllegalStateException("otro"))).isEmpty();
    }

    /** Lo que expone el controlador de PostgreSQL: {@code getServerErrorMessage()} con sus campos. */
    public static final class ErrorDelControlador extends SQLException {

        private static final long serialVersionUID = 1L;

        private final transient Diagnostico diagnostico;

        ErrorDelControlador(String estado, String mensaje, String restriccion, String contexto) {
            super(mensaje, estado);
            this.diagnostico = new Diagnostico(restriccion, contexto);
        }

        public Diagnostico getServerErrorMessage() {
            return diagnostico;
        }
    }

    /** Los campos del diagnóstico, con los nombres de {@code ServerErrorMessage}. */
    public static final class Diagnostico {

        private final String restriccion;
        private final String contexto;

        Diagnostico(String restriccion, String contexto) {
            this.restriccion = restriccion;
            this.contexto = contexto;
        }

        public String getConstraint() {
            return restriccion;
        }

        public String getWhere() {
            return contexto;
        }
    }
}
