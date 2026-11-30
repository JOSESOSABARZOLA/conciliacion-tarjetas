package com.veris.conciliacion.api.web.cortes;

import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService;
import com.veris.conciliacion.batch.aplicacion.corrida.CorridaQueryService.UltimaDelCorte;
import com.veris.conciliacion.batch.aplicacion.corte.CorteQueryService;
import com.veris.conciliacion.batch.aplicacion.corte.CorteQueryService.CorteDeBanco;
import com.veris.conciliacion.batch.aplicacion.ingesta.IngestaQueryService;
import java.util.List;
import java.util.Optional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Los cortes de un banco (OPA-074): de dónde parte el panel para conciliar. */
@RestController
public class CorteController {

    private final CorteQueryService cortes;
    private final CorridaQueryService corridas;
    private final IngestaQueryService ingesta;

    public CorteController(CorteQueryService cortes, CorridaQueryService corridas, IngestaQueryService ingesta) {
        this.cortes = cortes;
        this.corridas = corridas;
        this.ingesta = ingesta;
    }

    @GetMapping("/api/v1/cortes")
    public List<CorteResponse> delBanco(@RequestParam("bancoId") long bancoId) {
        return cortes.delBanco(bancoId).stream().map(this::respuesta).toList();
    }

    private CorteResponse respuesta(CorteDeBanco corte) {
        Optional<UltimaDelCorte> ultima = corridas.ultimaDelCorte(corte.id());
        return new CorteResponse(
                corte.id(),
                corte.bancoId(),
                corte.fechaDesde(),
                corte.fechaHasta(),
                corte.estado(),
                ingesta.insumosDelCorte(corte.bancoId(), corte.id()).size(),
                ultima.map(UltimaDelCorte::id).orElse(null),
                ultima.map(UltimaDelCorte::estado).orElse(null));
    }
}
