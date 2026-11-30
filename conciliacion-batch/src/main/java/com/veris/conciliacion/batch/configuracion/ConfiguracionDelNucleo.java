package com.veris.conciliacion.batch.configuracion;

import com.veris.conciliacion.core.expresiones.EvaluadorPropio;
import com.veris.conciliacion.core.parsing.Normalizer;
import com.veris.conciliacion.core.puertos.EvaluadorExpresiones;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Las piezas del núcleo que usa {@code batch}: el núcleo no conoce Spring, así que se crean aquí (DEC-008). */
@Configuration
public class ConfiguracionDelNucleo {

    /** El evaluador propio de las expresiones de los packs (DEC-009, DEC-061). */
    @Bean
    EvaluadorExpresiones evaluadorExpresiones() {
        return new EvaluadorPropio();
    }

    /** El parser declarativo (DOC-013 §3.1.3). */
    @Bean
    Normalizer normalizer(EvaluadorExpresiones evaluador) {
        return new Normalizer(evaluador);
    }
}
