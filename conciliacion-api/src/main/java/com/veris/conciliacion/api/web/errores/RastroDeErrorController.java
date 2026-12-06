package com.veris.conciliacion.api.web.errores;

import com.veris.conciliacion.api.web.comun.ErrorDeLaApi;
import com.veris.conciliacion.batch.aplicacion.errores.RastroDeErrorQueryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * El rastro de un error de la bandeja (SCR-008; OPA-081; HU-040, HU-051; AP-276): de dónde viene su vale, con qué lo
 * buscó el motor, qué encontró y qué se ha hecho con él. Lo ven todos los roles que consultan la bandeja.
 */
@RestController
public class RastroDeErrorController {

    private final RastroDeErrorQueryService rastros;

    public RastroDeErrorController(RastroDeErrorQueryService rastros) {
        this.rastros = rastros;
    }

    @GetMapping("/api/v1/errores/{id}/rastro")
    public RastroDeErrorResponse rastro(@PathVariable("id") long errorId) {
        return rastros.rastro(errorId)
                .map(RastroDeErrorResponse::de)
                .orElseThrow(() -> ErrorDeLaApi.noEncontrado("No existe el error " + errorId));
    }
}
