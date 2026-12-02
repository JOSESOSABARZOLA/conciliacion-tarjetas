package com.veris.conciliacion.api.configuracion;

import com.veris.conciliacion.batch.aplicacion.usuarios.UsuarioService;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Solo en el perfil {@code local}: da de alta un usuario sintético por rol para el acceso de prueba (AP-192, opción A;
 * AP-233: además del analista, la contadora, el auditor y el administrador, para recorrer todas las pantallas; DEC-020,
 * SEC-012). El dominio {@code .invalid} no existe (RFC 2606), así que los correos no son de nadie.
 */
@Component
@Profile("local")
public class UsuarioSinteticoLocal implements ApplicationRunner {

    public static final String CORREO = "analista@sintetico.invalid";

    /** Correo, nombre y rol de cada usuario sintético local, en este orden. */
    public static final List<List<String>> USUARIOS = List.of(
            List.of(CORREO, "Analista sintético", "ANALISTA"),
            List.of("contadora@sintetico.invalid", "Contadora sintética", "CONTADORA"),
            List.of("auditor@sintetico.invalid", "Auditor sintético", "AUDITOR"),
            List.of("admin@sintetico.invalid", "Administrador sintético", "ADMIN"));

    private static final Logger LOG = LoggerFactory.getLogger(UsuarioSinteticoLocal.class);

    private final UsuarioService usuarios;

    public UsuarioSinteticoLocal(UsuarioService usuarios) {
        this.usuarios = usuarios;
    }

    @Override
    public void run(ApplicationArguments argumentos) {
        for (List<String> usuario : USUARIOS) {
            long id = usuarios.asegurar(usuario.get(0), usuario.get(1), usuario.get(2));
            LOG.info("Acceso de prueba del perfil local: usuario sintético {} con rol {}", id, usuario.get(2));
        }
    }
}
