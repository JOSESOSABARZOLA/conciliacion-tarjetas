package com.veris.conciliacion.batch.configuracion;

import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/**
 * Las entidades y los repositorios de JPA viven en {@code batch.persistencia} (DEC-031, DEC-057), fuera del paquete
 * de la aplicación, que es donde Spring Boot los buscaría por omisión.
 */
@Configuration
@EntityScan("com.veris.conciliacion.batch.persistencia")
@EnableJpaRepositories("com.veris.conciliacion.batch.persistencia")
public class ConfiguracionPersistencia {}
