package com.veris.conciliacion.batch.corrida;

import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Registra el fallo de una corrida aunque la base tarde en volver (HV-08): mientras no responda, lo reintenta cada
 * cierto tiempo, hasta un máximo. Así la corrida no se queda en ejecución bloqueando su corte (CA-019-04) hasta que se
 * reinicie la aplicación. Al agotar el máximo, lo deja en el registro: el arranque sigue cubriéndola (§7.2 p. 4).
 */
final class RegistroDelFallo {

    private static final Logger LOG = LoggerFactory.getLogger(RegistroDelFallo.class);

    private final Duration intervalo;
    private final Duration maximo;

    RegistroDelFallo(Duration intervalo, Duration maximo) {
        this.intervalo = intervalo;
        this.maximo = maximo;
    }

    /**
     * Ejecuta el registro del fallo y lo reintenta mientras la conexión con la base falle. Otro error no se reintenta.
     * Nunca lanza: lo que no se pudo registrar queda como alerta.
     *
     * @param fallar el registro del fallo, que no cambia una corrida que ya no está en ejecución
     * @return si se registró
     */
    boolean registrar(long corridaId, Runnable fallar) {
        long limite = System.nanoTime() + maximo.toNanos();
        int intento = 1;
        while (true) {
            try {
                fallar.run();
                return true;
            } catch (RuntimeException e) {
                if (!FalloDeLaCorrida.perdidaDeConexion(e)) {
                    LOG.error("ALERTA: no se pudo registrar el fallo de la corrida {}", corridaId, e);
                    return false;
                }
                if (System.nanoTime() + intervalo.toNanos() - limite > 0) {
                    LOG.error(
                            "ALERTA: la base no respondió en {} y la corrida {} sigue en ejecución hasta que se"
                                    + " reinicie la aplicación",
                            maximo,
                            corridaId,
                            e);
                    return false;
                }
                LOG.warn(
                        "La base no responde: se registrará el fallo de la corrida {} dentro de {} (intento {})",
                        corridaId,
                        intervalo,
                        intento);
            }
            if (!esperar()) {
                LOG.error("ALERTA: se interrumpió el registro del fallo de la corrida {}", corridaId);
                return false;
            }
            intento++;
        }
    }

    private boolean esperar() {
        try {
            Thread.sleep(intervalo);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
