package com.veris.conciliacion.batch.aplicacion.comun;

import java.lang.reflect.InvocationTargetException;
import java.sql.SQLException;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Las restricciones y los triggers del modelo que tienen su traducción ({@code ERROR_HANDLING_DESIGN.md §4}). El
 * servicio comprueba la regla antes de escribir; si aun así salta la base, esto dice cuál fue para traducirla.
 *
 * <p>Se reconocen por su nombre en el diagnóstico de PostgreSQL, nunca por el texto del mensaje, que cambia con la
 * versión y el idioma del servidor: una restricción, por el campo {@code constraint}; un trigger, por el nombre de su
 * función en el campo {@code where}, porque {@code RAISE EXCEPTION} no rellena {@code constraint}; el permiso denegado
 * de V004, por su SQLSTATE {@code 42501}, porque no tiene nombre.
 */
public enum RestriccionDelModelo {

    /** {@code ux_archivos_hash}: la ingesta lo responde como repetido, no como error (HV-10). */
    ARCHIVO_REPETIDO(Set.of("ux_archivos_hash"), Set.of()),

    /** {@code ux_corr_en_ejecucion}. */
    CORRIDA_EN_EJECUCION(Set.of("ux_corr_en_ejecucion"), Set.of()),

    /** {@code tg_corte_inmutable} ({@code fn_corte_inmutable}); {@code tg_err_corte_abierto} y {@code tg_corr_corte_abierto} ({@code fn_corte_abierto}). */
    CORTE_CERRADO(Set.of(), Set.of("fn_corte_inmutable", "fn_corte_abierto")),

    /** {@code tg_corrida_carga_valida}. */
    CARGA_DEL_REPORTE_NO_VALIDA(Set.of(), Set.of("fn_corrida_carga_valida")),

    /** {@code tg_corrida_inmutable} y {@code tg_pbv_inmutable}. */
    CAMBIO_NO_PERMITIDO(Set.of(), Set.of("fn_corrida_inmutable", "fn_pbv_inmutable")),

    /** {@code ux_match_tx_vivo} y {@code ux_match_cxc_vivo}. */
    CRUCE_VIVO(Set.of("ux_match_tx_vivo", "ux_match_cxc_vivo"), Set.of()),

    /** {@code ux_err_tx_abierto}: la corrida reutiliza el error abierto; si salta, es un defecto. */
    ERROR_ABIERTO_REPETIDO(Set.of("ux_err_tx_abierto"), Set.of()),

    /** {@code ck_err_descarte}. */
    DESCARTE_SIN_JUSTIFICACION(Set.of("ck_err_descarte"), Set.of()),

    /** {@code ux_sobrante_tx_vivo}. */
    SOBRANTE_VIVO(Set.of("ux_sobrante_tx_vivo"), Set.of()),

    /** {@code ux_expdet_tx}, {@code ux_expdet_sobrante} y {@code ux_expdet_pec}. */
    EXPORTACION_VIVA(Set.of("ux_expdet_tx", "ux_expdet_sobrante", "ux_expdet_pec"), Set.of()),

    /** {@code ux_pbv_publicado_vigencia}. */
    VIGENCIA_SOLAPADA(Set.of("ux_pbv_publicado_vigencia"), Set.of()),

    /** El {@code UNIQUE} de {@code usuarios.email}, con el nombre que le da PostgreSQL. */
    CORREO_REPETIDO(Set.of("usuarios_email_key"), Set.of()),

    /** {@code ux_liq_numero}: el archivo repetido se comprueba al validarlo; si salta, es un defecto. */
    LIQUIDACION_REPETIDA(Set.of("ux_liq_numero"), Set.of()),

    /** {@code tg_pec_inmutable}: un defecto. */
    ESTADO_DE_CUENTA_INMUTABLE(Set.of(), Set.of("fn_pec_inmutable")),

    /** {@code tg_cb_cuadra}, {@code tg_cbl_cuadra} y {@code tg_cbp_cuadra}: un defecto. */
    CRUCE_BANCARIO_DESCUADRADO(Set.of(), Set.of("fn_cruce_bancario_cuadra")),

    /** La aplicación intentó algo que V004 no le permite, como borrar o modificar la auditoría. */
    PERMISO_DENEGADO(Set.of(), Set.of());

    /** {@code insufficient_privilege}. */
    private static final String SIN_PRIVILEGIO = "42501";

    /** {@code raise_exception}: lo que lanza un trigger con {@code RAISE EXCEPTION}. */
    private static final String EXCEPCION_DE_UN_TRIGGER = "P0001";

    /** Una cadena de causas más larga no viene de la base de datos. */
    private static final int PROFUNDIDAD = 20;

    private final Set<String> restricciones;
    private final Set<String> funciones;

    RestriccionDelModelo(Set<String> restricciones, Set<String> funciones) {
        this.restricciones = restricciones;
        this.funciones = funciones;
    }

    /** Los nombres de las restricciones e índices únicos que se reconocen. */
    public Set<String> restricciones() {
        return restricciones;
    }

    /** Los nombres de las funciones de los triggers que se reconocen. */
    public Set<String> funciones() {
        return funciones;
    }

    /**
     * La restricción del modelo que causó el error, si alguna de sus causas es un error de PostgreSQL que se reconoce.
     * Se recorren las causas y, en un lote JDBC, los errores encadenados.
     */
    public static Optional<RestriccionDelModelo> de(Throwable error) {
        Set<Throwable> vistos = Collections.newSetFromMap(new IdentityHashMap<>());
        Deque<Throwable> pendientes = new ArrayDeque<>();
        pendientes.add(error);
        while (!pendientes.isEmpty() && vistos.size() < PROFUNDIDAD) {
            Throwable causa = pendientes.poll();
            if (!vistos.add(causa)) {
                continue;
            }
            if (causa instanceof SQLException sql) {
                Optional<RestriccionDelModelo> reconocida = de(sql);
                if (reconocida.isPresent()) {
                    return reconocida;
                }
                if (sql.getNextException() != null) {
                    pendientes.add(sql.getNextException());
                }
            }
            if (causa.getCause() != null) {
                pendientes.add(causa.getCause());
            }
        }
        return Optional.empty();
    }

    private static Optional<RestriccionDelModelo> de(SQLException error) {
        if (SIN_PRIVILEGIO.equals(error.getSQLState())) {
            return Optional.of(PERMISO_DENEGADO);
        }
        Optional<Diagnostico> diagnostico = Diagnostico.de(error);
        Optional<String> restriccion = diagnostico.map(Diagnostico::restriccion);
        if (restriccion.isPresent()) {
            return Arrays.stream(values())
                    .filter(valor -> valor.restricciones.contains(restriccion.get()))
                    .findFirst();
        }
        Optional<String> contexto = diagnostico.map(Diagnostico::contexto);
        if (EXCEPCION_DE_UN_TRIGGER.equals(error.getSQLState()) && contexto.isPresent()) {
            return Arrays.stream(values())
                    .filter(valor -> valor.funciones.stream().anyMatch(funcion -> llama(contexto.get(), funcion)))
                    .findFirst();
        }
        return Optional.empty();
    }

    /**
     * El contexto nombra la función con sus paréntesis, con su esquema o sin él según el {@code search_path}: {@code
     * PL/pgSQL function fn_corte_abierto() line 5 at RAISE}. El nombre tiene que estar entero.
     */
    private static boolean llama(String contexto, String funcion) {
        return Pattern.compile("(?<![\\w$])" + Pattern.quote(funcion) + "\\(")
                .matcher(contexto)
                .find();
    }

    /**
     * Los campos del diagnóstico de PostgreSQL ({@code ServerErrorMessage} del controlador). Se leen por reflexión
     * porque el controlador es una dependencia de ejecución de {@code conciliacion-api}: este módulo no lo tiene para
     * compilar. Si el error no es del controlador de PostgreSQL, no hay diagnóstico.
     */
    private record Diagnostico(String restriccion, String contexto) {

        static Optional<Diagnostico> de(SQLException error) {
            try {
                Object mensaje =
                        error.getClass().getMethod("getServerErrorMessage").invoke(error);
                if (mensaje == null) {
                    return Optional.empty();
                }
                return Optional.of(new Diagnostico(campo(mensaje, "getConstraint"), campo(mensaje, "getWhere")));
            } catch (NoSuchMethodException | IllegalAccessException | InvocationTargetException e) {
                return Optional.empty();
            }
        }

        private static String campo(Object mensaje, String metodo)
                throws NoSuchMethodException, IllegalAccessException, InvocationTargetException {
            Object valor = mensaje.getClass().getMethod(metodo).invoke(mensaje);
            return valor instanceof String texto && !texto.isBlank() ? texto : null;
        }
    }
}
