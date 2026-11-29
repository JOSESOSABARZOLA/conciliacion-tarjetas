package com.veris.conciliacion.api;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * La aplicación de backend: una sola, que reúne la API, los procesos y el núcleo (DEC-004).
 *
 * <p>Busca componentes en {@code api} y {@code batch}; el núcleo no tiene componentes de Spring.
 */
@SpringBootApplication(scanBasePackages = {"com.veris.conciliacion.api", "com.veris.conciliacion.batch"})
public class AplicacionConciliacion {

    public static void main(String[] args) {
        SpringApplication.run(AplicacionConciliacion.class, args);
    }
}
