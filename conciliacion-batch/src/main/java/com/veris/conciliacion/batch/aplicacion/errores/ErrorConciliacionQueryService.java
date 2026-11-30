package com.veris.conciliacion.batch.aplicacion.errores;

import com.veris.conciliacion.batch.persistencia.errores.ErrorConciliacionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Consultas de los errores de conciliación. Solo lee. */
@Service
public class ErrorConciliacionQueryService {

    private final ErrorConciliacionRepository errores;

    public ErrorConciliacionQueryService(ErrorConciliacionRepository errores) {
        this.errores = errores;
    }

    @Transactional(readOnly = true)
    public long abiertosDelCorte(long corteId) {
        return errores.abiertosDelCorte(corteId);
    }
}
