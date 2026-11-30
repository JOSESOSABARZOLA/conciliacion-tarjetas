package com.veris.conciliacion.batch.corrida;

import com.veris.conciliacion.batch.aplicacion.corrida.CorridaService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Al arrancar, una corrida que quedó en ejecución no tiene job vivo, porque hay una sola instancia (DEC-024): pasa a
 * {@code FALLIDA} para que no bloquee su corte, y otra corrida del corte la retoma (§7.2 p. 4).
 */
@Component
public class RecuperacionDeCorridas implements ApplicationRunner {

    private static final Logger LOG = LoggerFactory.getLogger(RecuperacionDeCorridas.class);

    private final CorridaService corridas;

    public RecuperacionDeCorridas(CorridaService corridas) {
        this.corridas = corridas;
    }

    @Override
    public void run(ApplicationArguments argumentos) {
        int interrumpidas = corridas.marcarInterrumpidas();
        if (interrumpidas > 0) {
            LOG.error("ALERTA: {} corridas quedaron interrumpidas por un reinicio y pasan a FALLIDA", interrumpidas);
        }
    }
}
