package com.veris.conciliacion.batch.aplicacion.catalogos;

import com.veris.conciliacion.batch.persistencia.catalogos.CatalogoRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lo que se escribe en los catálogos fuera de las semillas: por ahora, solo la cuenta sintética del perfil local
 * (AP-226). Las cuentas reales llegan con una migración, con el dato que entregue VERIS.
 */
@Service
public class CatalogoService {

    private final CatalogoRepository catalogo;

    public CatalogoService(CatalogoRepository catalogo) {
        this.catalogo = catalogo;
    }

    /** @return el id de la cuenta, nueva o la que ya existía */
    @Transactional
    public long asegurarCuenta(long bancoId, String numero, String descripcion) {
        return catalogo.asegurarCuenta(bancoId, numero, descripcion);
    }
}
