package com.veris.conciliacion.api.acceso;

import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioQueryService;
import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioService;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;

/**
 * Crea el primer administrador al arrancar, con lo que da TI (DEC-075 §2.2), solo si no hay ningún administrador
 * activo. Debe cambiar su contraseña en el primer ingreso. Ni la contraseña ni el correo llegan al registro.
 */
public final class AdministradorInicial implements ApplicationRunner {

    private static final Logger LOG = LoggerFactory.getLogger(AdministradorInicial.class);

    private final PropiedadesAdministradorInicial propiedades;
    private final GestorDeClaves claves;
    private final UsuarioQueryService consultas;
    private final UsuarioService usuarios;

    public AdministradorInicial(
            PropiedadesAdministradorInicial propiedades,
            GestorDeClaves claves,
            UsuarioQueryService consultas,
            UsuarioService usuarios) {
        this.propiedades = propiedades;
        this.claves = claves;
        this.consultas = consultas;
        this.usuarios = usuarios;
    }

    @Override
    public void run(ApplicationArguments argumentos) {
        if (propiedades.vacias()) {
            if (!consultas.hayAdministradorActivo()) {
                LOG.warn("No hay ningún administrador activo: nadie puede dar de alta usuarios. Dé"
                        + " CONCILIACION_ADMIN_INICIAL_EMAIL, _NOMBRE y _CLAVE y vuelva a arrancar (DEC-075)");
            }
            return;
        }
        if (!propiedades.completas()) {
            throw new IllegalStateException(
                    "CONCILIACION_ADMIN_INICIAL_EMAIL, _NOMBRE y _CLAVE van las tres juntas," + " o ninguna (DEC-075)");
        }
        if (!propiedades.email().contains("@")) {
            throw new IllegalStateException("CONCILIACION_ADMIN_INICIAL_EMAIL no es un correo");
        }
        claves.problemaDe(propiedades.clave()).ifPresent(motivo -> {
            throw new IllegalStateException("CONCILIACION_ADMIN_INICIAL_CLAVE no cumple la política: " + motivo);
        });
        if (consultas.hayAdministradorActivo()) {
            LOG.info("Ya hay un administrador activo: CONCILIACION_ADMIN_INICIAL_* no se usa y puede retirarse");
            return;
        }
        Optional<Long> creado = usuarios.crearAdministradorInicial(
                propiedades.email(),
                propiedades.nombre(),
                claves.huellaDeNueva(propiedades.clave(), "clave"),
                consultas.idDelSistema());
        creado.ifPresent(id -> LOG.info(
                "Primer administrador creado (usuario {}): debe cambiar su contraseña al entrar. Retire"
                        + " CONCILIACION_ADMIN_INICIAL_CLAVE",
                id));
    }
}
