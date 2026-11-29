package com.veris.conciliacion.batch.aplicacion.parametros;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.stereotype.Service;

/**
 * Los packs desplegados en esta instancia, en memoria: se compilan una vez por despliegue (DOC-013 §3.1.6). Solo lee.
 */
@Service
public class BankPackQueryService {

    private final AtomicReference<ResultadoDespliegue> actual = new AtomicReference<>(ResultadoDespliegue.vacio());

    /** El último despliegue, con los packs habilitados y los motivos de los deshabilitados. */
    public ResultadoDespliegue estado() {
        return actual.get();
    }

    /** El pack habilitado de un banco; vacío si no tiene pack o si quedó deshabilitado. */
    public Optional<PackDesplegado> packDe(String codigoBanco) {
        return Optional.ofNullable(actual.get().habilitados().get(codigoBanco));
    }

    /** El pack común, si quedó habilitado. */
    public Optional<PackDesplegado> comun() {
        return actual.get().comun();
    }

    void reemplazar(ResultadoDespliegue resultado) {
        actual.set(resultado);
    }
}
