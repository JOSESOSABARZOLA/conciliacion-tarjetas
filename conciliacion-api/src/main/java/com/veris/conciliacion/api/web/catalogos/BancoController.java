package com.veris.conciliacion.api.web.catalogos;

import com.veris.conciliacion.batch.aplicacion.catalogos.CatalogoQueryService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** El catálogo de bancos. */
@RestController
public class BancoController {

    private final CatalogoQueryService catalogos;

    public BancoController(CatalogoQueryService catalogos) {
        this.catalogos = catalogos;
    }

    @GetMapping("/api/v1/bancos")
    public List<BancoResponse> bancos() {
        return catalogos.bancos().stream()
                .map(banco -> new BancoResponse(
                        banco.id(),
                        banco.codigo(),
                        banco.nombre(),
                        banco.esAdquirente(),
                        banco.esReceptor(),
                        banco.marcas()))
                .toList();
    }
}
