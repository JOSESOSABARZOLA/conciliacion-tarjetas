package com.veris.conciliacion.api.configuracion;

import java.util.Arrays;
import java.util.Set;
import org.springframework.boot.context.event.ApplicationEnvironmentPreparedEvent;
import org.springframework.context.ApplicationListener;

/**
 * Impide arrancar sin exactamente uno de los perfiles {@code local}, {@code staging} y {@code prod}
 * (P-01, {@code ENVIRONMENT_CONFIGURATION.md §2}).
 *
 * <p>Actúa cuando Spring prepara el entorno, antes de crear ningún componente. Lo registra
 * {@code AplicacionConciliacion.crear()}; las pruebas no pasan por ahí y no usan perfil (P-04).
 */
public final class ValidadorDePerfil implements ApplicationListener<ApplicationEnvironmentPreparedEvent> {

    static final Set<String> PERFILES_PERMITIDOS = Set.of("local", "staging", "prod");

    @Override
    public void onApplicationEvent(ApplicationEnvironmentPreparedEvent evento) {
        validar(evento.getEnvironment().getActiveProfiles());
    }

    /**
     * Comprueba los perfiles activos.
     *
     * @param perfilesActivos los perfiles activos del entorno
     * @throws IllegalStateException si no hay exactamente uno de los permitidos
     */
    static void validar(String... perfilesActivos) {
        if (perfilesActivos.length != 1 || !PERFILES_PERMITIDOS.contains(perfilesActivos[0])) {
            throw new IllegalStateException("Perfil no válido: "
                    + (perfilesActivos.length == 0 ? "ninguno" : Arrays.toString(perfilesActivos))
                    + ". SPRING_PROFILES_ACTIVE debe tener exactamente uno de local, staging o prod (P-01).");
        }
    }
}
