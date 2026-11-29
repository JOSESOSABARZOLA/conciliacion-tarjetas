package com.veris.conciliacion.api;

import com.veris.conciliacion.api.configuracion.ValidadorDePerfil;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * La aplicación de backend: una sola, que reúne la API, los procesos y el núcleo (DEC-004).
 *
 * <p>Busca componentes y propiedades en {@code api} y {@code batch}; el núcleo no tiene componentes de
 * Spring. Las propiedades se validan al arrancar: si falta una obligatoria, no arranca (SEC-072).
 */
@SpringBootApplication(scanBasePackages = {"com.veris.conciliacion.api", "com.veris.conciliacion.batch"})
@ConfigurationPropertiesScan({"com.veris.conciliacion.api", "com.veris.conciliacion.batch"})
public class AplicacionConciliacion {

    public static void main(String[] args) {
        crear().run(args);
    }

    /**
     * La aplicación con la comprobación del perfil (P-01). Las pruebas con {@code @SpringBootTest} no
     * pasan por aquí y no usan perfil (P-04).
     *
     * @return la aplicación lista para ejecutarse
     */
    public static SpringApplication crear() {
        SpringApplication aplicacion = new SpringApplication(AplicacionConciliacion.class);
        aplicacion.addListeners(new ValidadorDePerfil());
        return aplicacion;
    }
}
