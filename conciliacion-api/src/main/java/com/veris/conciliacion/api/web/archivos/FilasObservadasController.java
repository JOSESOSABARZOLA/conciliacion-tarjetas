package com.veris.conciliacion.api.web.archivos;

import com.veris.conciliacion.api.web.comun.ErrorDeLaApi;
import com.veris.conciliacion.batch.aplicacion.ingesta.FilasObservadasQueryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * Las filas de un archivo que la lectura dejó observadas o apartadas, con su motivo y su contenido tal como llegó
 * (SCR-003, SCR-004; OPA-082; AP-276). Lo ven todos los roles que consultan los archivos.
 */
@RestController
public class FilasObservadasController {

    private final FilasObservadasQueryService filas;

    public FilasObservadasController(FilasObservadasQueryService filas) {
        this.filas = filas;
    }

    @GetMapping("/api/v1/archivos/{id}/filas-observadas")
    public FilasObservadasResponse filasObservadas(@PathVariable("id") long archivoId) {
        return filas.deArchivo(archivoId)
                .map(FilasObservadasResponse::de)
                .orElseThrow(() -> ErrorDeLaApi.noEncontrado("No existe el archivo " + archivoId));
    }
}
